package org.gms.net.server.channel.handlers;

import org.gms.client.Client;
import org.gms.client.Character;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ModifyInventory;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.config.GameConfig;
import org.gms.constants.id.ItemId;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.server.CashShop;
import org.gms.server.StorageBag;
import org.gms.server.ItemInformationProvider;
import org.gms.server.maps.FieldLimit;
import org.gms.server.maps.MapleMap;
import org.gms.util.I18nUtil;
import org.gms.util.PacketCreator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Point;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.concurrent.locks.Lock;

/**
 * 收纳背包 C→S handler（BAG_WINDOW 0x3724）— 2026-11-30 实现 + 2026-12-01 全功能扩展。
 *
 * 5 分类对应 InventoryType EQUIP/USE/SETUP/ETC/CASH，独立额外储物空间，per-character。
 * 服务端权威：每次操作后回整包快照。道具存 inventoryitems(type 10..14)/inventoryequipment，
 * 复用 ItemFactory 序列化，不动 Character.load/save 主链。
 *
 * === 2026-12-01 P0 并发修复 ===
 * 所有操作整体包在 StorageBag.lockFor(charId, kind) 共享锁内，load→mod→save 串行原子，
 * 杜绝旧实现「每请求 new 实例 + 私有锁」导致的并发整包覆盖丢道具。
 *
 * === 2026-12-01 新增 action ===
 * 5 AUTO：按当前标签的 InventoryType 把角色背包正槽道具逐件移入扩展背包（一次原子操作）。
 * 6 SORT：按 itemId 排序当前标签格子内道具（move 语义）。
 * 7 EXPAND：确认后扣 1000 点券，当前标签 slotLimit +5，硬顶拒绝，DB 持久化，失败原子回滚。
 *
 * 请求 wire: byte action(0 OPEN/1 WITHDRAW/2 DEPOSIT/3 MERGE/4 MOVE/5 AUTO/6 SORT/7 EXPAND/8 DROP_STAGE)
 *          + byte bagKind(0..4)
 *          + [WITHDRAW: short bagSlot] [DEPOSIT: short invSlot [,short qty [,short target [,int itemId,short sourceQty]]]]
 *          + [MOVE: short from, short to] [EXPAND: optional short originalLimit]
 */
public final class BagWindowHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(BagWindowHandler.class);

    /** 2026-12-01 扩槽：1000 点券 → +5 格（独立上限，每标签）。 */
    private static final int EXPAND_COST = 1000;
    private static final int EXPAND_DELTA = 5;

    /** 保留原件以备失败还原，入袋副本使用本次存入数量。 */
    private static Item copyWithQuantity(Item src, int qty) {
        Item copy = src.copyForTransfer();
        // Item.copy 会重新加载宠物，读取失败会把 ID 变成 -1。此时不能扣原件。
        if (copy.getPetId() != src.getPetId()) return null;
        copy.setGiftFrom(src.getGiftFrom());
        copy.setQuantity((short) qty);
        return copy;
    }

    // 活跃宠物被 removeFromSlot 移除时会注销饥饿计时并写库，背包回滚无法恢复这些状态。
    private static boolean canTransferPet(Character chr, Item item) {
        int petId = item.getPetId();
        if (petId < 0) return !ItemConstants.isPet(item.getItemId());
        return item.getQuantity() == 1 && item.getPet() != null && item.getPet().getUniqueId() == petId
                && !item.getPet().isSummoned() && chr.getPetIndex(petId) < 0;
    }

    private static boolean needsOwnSlot(Item item) {
        return item.getPetId() >= 0 || (item.getGiftFrom() != null && !item.getGiftFrom().isEmpty());
    }

    /** 旧客户端 0 / -1 都表示整叠。这里只准备副本，接收格核验成功前不扣原件。 */
    private static Item prepareWithdrawal(Client c, Character chr, Item source, int qty) {
        if (source == null || qty < -1 || qty > source.getQuantity() || !canTransferPet(chr, source)) {
            c.sendPacket(PacketCreator.showItemUnavailable());
            return null;
        }
        if (qty <= 0 || qty == source.getQuantity()) return source;
        Item part = copyWithQuantity(source, qty);
        if (part == null) c.sendPacket(PacketCreator.showItemUnavailable());
        return part;
    }

    private static void takeFromBag(StorageBag bag, int slot, Item source, Item part) {
        if (source == part) bag.takeOut(slot);
        else source.setQuantity((short) (source.getQuantity() - part.getQuantity()));
    }

    // 调用者已持背包锁并检查空槽、数量上限。非装备由 addFromDrop 再次构造，需要复核实际落格对象。
    private static boolean addAt(Client c, Inventory inv, Item item, short slot) {
        if (!InventoryManipulator.addFromDrop(c, item, slot)) return false;
        Item placed = inv.getItem(slot);
        if (placed == null || placed.getPetId() != item.getPetId()) {
            if (placed != null) {
                inv.removeSlot(slot);
                c.sendPacket(PacketCreator.modifyInventory(true, List.of(new ModifyInventory(3, placed))));
            }
            c.sendPacket(PacketCreator.showItemUnavailable());
            return false;
        }
        placed.setGiftFrom(item.getGiftFrom());
        return true;
    }

    /** 调用方持收纳锁。背包只能整叠接收，禁止先部分合入再尝试找空格。 */
    private static void placeInInventory(Client c, Character chr, StorageBag bag, short bagSlot, int qty, short target) {
        Item source = bag.getItem(bagSlot);
        if (source == null || target < -1) return;
        InventoryType type = source.getInventoryType();
        Inventory inv = chr.getInventory(type);
        if (inv == null || target > inv.getSlotLimit()) return;
        inv.lockInventory();
        try {
            Item item = prepareWithdrawal(c, chr, source, qty);
            if (item == null) return;
            ItemInformationProvider ii = ItemInformationProvider.getInstance();
            short max = type == InventoryType.EQUIP ? 1 : ii.getSlotMax(c, item.getItemId());
            if (item.getQuantity() > max || (ii.isPickupRestricted(item.getItemId())
                    && chr.haveItemWithId(item.getItemId(), true))) {
                c.sendPacket(PacketCreator.showItemUnavailable());
                return;
            }
            Item dst = target > 0 ? inv.getItem(target) : null;
            Item merge = null;
            if (dst != null && StorageBag.canMergeWhole(dst, item, max)) {
                merge = dst;
            } else if (target <= 0) {
                for (Item current : inv.listById(item.getItemId())) {
                    if (StorageBag.canMergeWhole(current, item, max)) {
                        merge = current;
                        break;
                    }
                }
            }

            short dest = target;
            short spare = -1;
            if (merge == null) {
                if (dest <= 0) dest = inv.getNextFreeSlot();
                if (dst != null) spare = inv.getNextFreeSlot();
                if (dest <= 0 || dest > inv.getSlotLimit() || inv.getItem(dest) != dst
                        || (dst != null && (spare <= 0 || spare == dest || spare > inv.getSlotLimit()
                            || inv.getItem(spare) != null || !canTransferPet(chr, dst)))) {
                    c.sendPacket(PacketCreator.getShowInventoryFull());
                    return;
                }
            }

            short before = source.getQuantity();
            short mergeBefore = merge == null ? 0 : merge.getQuantity();
            boolean committed = false;
            boolean adding = false;
            try {
                takeFromBag(bag, bagSlot, source, item);
                if (merge != null) {
                    merge.setQuantity((short) (mergeBefore + item.getQuantity()));
                } else {
                    if (dst != null) {
                        // 唯一的移动路径是把目标原件移到已预留的另一空格。
                        inv.move(dest, spare, max);
                        c.sendPacket(PacketCreator.modifyInventory(true, List.of(new ModifyInventory(2, dst, dest))));
                    }
                    if (inv.getItem(dest) != null) return;
                    adding = true;
                    if (!addAt(c, inv, item, dest)) return;
                }
                bag.save();
                committed = true;
            } finally {
                if (!committed) {
                    List<ModifyInventory> undo = new ArrayList<>(2);
                    if (merge != null) {
                        merge.setQuantity(mergeBefore);
                    } else {
                        Item placed = adding ? inv.getItem(dest) : null;
                        if (placed != null) {
                            inv.removeSlot(dest);
                            undo.add(new ModifyInventory(3, placed));
                        }
                        if (dst != null && inv.getItem(spare) == dst && inv.getItem(dest) == null) {
                            inv.move(spare, dest, max);
                            undo.add(new ModifyInventory(2, dst, spare));
                        }
                    }
                    if (item == source) bag.restore(bagSlot, source);
                    else source.setQuantity(before);
                    if (!undo.isEmpty()) c.sendPacket(PacketCreator.modifyInventory(true, undo));
                }
            }
            if (merge != null) {
                c.sendPacket(PacketCreator.modifyInventory(true, List.of(new ModifyInventory(1, merge))));
                c.sendPacket(PacketCreator.getShowItemGain(item.getItemId(), item.getQuantity()));
            } else if (type == InventoryType.EQUIP && item == source) {
                StorageBag.recordUnequipReturn(item, chr.getId(), bag.getKind(), bagSlot);
            }
        } finally {
            inv.unlockInventory();
        }
    }

    private record StageDrop(MapleMap map, Point origin, Item item) {}

    /** 在分类锁内先核验并保存扣减。拒绝、准备失败和保存失败均不发布地图物品。 */
    private static StageDrop prepareStageDrop(Client c, Character chr, StorageBag bag, int slot, int qty) {
        Item source = bag.getItem(slot);
        if (source == null) return null;
        MapleMap map = chr.getMap();
        int itemId = source.getItemId();
        int protectedFlags = ItemConstants.LOCK | ItemConstants.UNTRADEABLE | ItemConstants.ACCOUNT_SHARING
                | ItemConstants.MERGE_UNTRADEABLE | ItemConstants.SANDBOX;
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        if (map == null || map.getCharacterById(chr.getId()) != chr || FieldLimit.DROP_LIMIT.check(map.getFieldLimit())
                || chr.getTrade() != null || chr.getMiniGame() != null
                || (chr.isGM() && chr.gmLevel() < GameConfig.getServerInt("minimum_gm_level_to_drop"))
                || (source.getFlag() & protectedFlags) != 0 || ii.isCash(itemId) || ii.isDropRestricted(itemId)
                || source.getPetId() >= 0 || ItemConstants.isPet(itemId) || ItemId.isWeddingRing(itemId)
                || ItemConstants.isNewYearCardEtc(itemId)
                || (ItemConstants.isRechargeable(itemId) && qty > 0 && qty != source.getQuantity())) {
            chr.dropMessage(1, I18nUtil.getMessage("BagWindowHandler.dropRejected"));
            return null;
        }
        Item item = prepareWithdrawal(c, chr, source, qty);
        if (item == null) return null;
        Point origin = new Point(chr.getPosition());
        if (map.calcDropPos(new Point(origin), origin) == null || chr.getMap() != map) {
            chr.dropMessage(1, I18nUtil.getMessage("BagWindowHandler.dropRejected"));
            return null;
        }
        StageDrop drop = new StageDrop(map, origin, item);
        short before = source.getQuantity();
        boolean saved = false;
        try {
            takeFromBag(bag, slot, source, item);
            bag.save();
            saved = true;
            return drop;
        } finally {
            if (!saved) {
                if (item == source) bag.restore(slot, source);
                else source.setQuantity(before);
            }
        }
    }

    // 调用者持有分类锁。背包锁覆盖校验、预留接收格、交换和保存，避免部分交换覆盖来源余量。
    private record ExpectedSource(int itemId, short quantity) {}

    private static void deposit(Client c, Character chr, StorageBag bag, InventoryType type,
                                short slot, short requested, short target, ExpectedSource expected) {
        Inventory inv = chr.getInventory(type);
        // 旧客户端用 -1 表示装备图标不显示数量，整件存入与 0 同义。
        if (requested == -1 && type == InventoryType.EQUIP) requested = 0;
        if (inv == null || slot <= 0 || requested < 0 || target < -1 || target >= bag.getSlotLimit()) return;
        inv.lockInventory();
        try {
            Item source = inv.getItem(slot);
            if (expected != null && (source == null || source.getItemId() != expected.itemId()
                    || source.getQuantity() != expected.quantity())) return;
            if (source == null || source.getPosition() != slot || source.getInventoryType() != type
                    || !StorageBag.accepts(bag.getKind(), source.getItemId()) || !canTransferPet(chr, source)) {
                c.sendPacket(PacketCreator.showItemUnavailable());
                return;
            }
            short before = source.getQuantity();
            short amount = requested == 0 ? before : requested;
            if (amount <= 0 || amount > before || slot > inv.getSlotLimit()) return;

            // store 可选任一同类栈合并。按对象记录数量，以便保存异常时还原共享缓存。
            Item incoming = copyWithQuantity(source, amount);
            if (incoming == null) {
                c.sendPacket(PacketCreator.showItemUnavailable());
                return;
            }
            Item previous = target >= 0 ? bag.getItem(target) : null;
            IdentityHashMap<Item, Short> stackCounts = new IdentityHashMap<>(1);
            boolean separate = needsOwnSlot(source);
            for (Item stack : bag.getItems()) {
                if ((target < 0 || stack == previous) && stack.getItemId() == source.getItemId()) {
                    stackCounts.put(stack, stack.getQuantity());
                    separate |= needsOwnSlot(stack);
                }
            }
            ItemInformationProvider ii = ItemInformationProvider.getInstance();
            int max = separate ? 0 : ii.getSlotMax(c, source.getItemId());
            boolean stored = target < 0 ? bag.store(incoming, max) : bag.storeAt(incoming, target, max);
            short receive = -1;
            if (!stored) {
                if (previous == null) {
                    c.sendPacket(PacketCreator.getShowInventoryFull());
                    return;
                }
                if (!canTransferPet(chr, previous)) {
                    c.sendPacket(PacketCreator.showItemUnavailable());
                    return;
                }
                // 禁止 addFromDrop 回退到分栈路径。该路径可能先合并一部分，再因无空格而失败。
                receive = amount == before ? slot : inv.getNextFreeSlot();
                if (receive <= 0 || receive > inv.getSlotLimit() || (receive != slot && inv.getItem(receive) != null)
                        || previous.getInventoryType() != type || previous.getQuantity() <= 0
                        || previous.getQuantity() > (type == InventoryType.EQUIP ? 1 : ii.getSlotMax(c, previous.getItemId()))) {
                    c.sendPacket(PacketCreator.getShowInventoryFull());
                    return;
                }
                bag.takeOut(target);
                if (!bag.storeAt(incoming, target)) {
                    bag.restore(target, previous);
                    return;
                }
            }

            boolean committed = false;
            boolean returning = false;
            try {
                InventoryManipulator.removeFromSlot(c, type, slot, amount, true, false);
                if (receive > 0) {
                    if (inv.getItem(receive) != null) return;
                    returning = true;
                    if (!addAt(c, inv, previous, receive)) return;
                }
                // 本分支自行保存一次，外层 changed 保持 false。落库异常时同样恢复背包原件。
                bag.save();
                committed = true;
            } finally {
                if (!committed) {
                    List<ModifyInventory> undo = new ArrayList<>(2);
                    if (receive > 0) {
                        Item returned = inv.getItem(receive);
                        if (returning && returned != null && returned != source) {
                            inv.removeSlot(receive);
                            undo.add(new ModifyInventory(3, returned));
                        }
                        bag.takeOut(target);
                        bag.restore(target, previous);
                    } else if (bag.getItem(incoming.getPosition()) == incoming) {
                        bag.takeOut(incoming.getPosition());
                    } else {
                        stackCounts.forEach(Item::setQuantity);
                    }
                    // 原槽始终受锁保护。直接还原原件，避免拾取限制或自动堆叠阻止回滚。
                    source.setQuantity(before);
                    boolean removed = inv.getItem(slot) == null;
                    if (removed) inv.addItemAt(slot, source);
                    undo.add(new ModifyInventory(removed ? 0 : 1, source));
                    c.sendPacket(PacketCreator.modifyInventory(true, undo));
                }
            }
        } finally {
            inv.unlockInventory();
        }
    }

    private record AutoMove(short slot, Item source, Item stored) {}

    /** AUTO 按当前分类收集整叠物品。沿用 store(item) 的独立落格行为，不自动合并。 */
    private static int collect(Client c, Character chr, StorageBag bag, InventoryType type) {
        Inventory inv = chr.getInventory(type);
        if (inv == null || bag.isAtLimit()) return 0;
        List<AutoMove> moves = new ArrayList<>();
        inv.lockInventory();
        try {
            boolean committed = false;
            try {
                for (Item source : inv.list()) {
                    if (bag.isAtLimit()) break;
                    if (source == null || source.getQuantity() <= 0 || source.getInventoryType() != type
                            || !StorageBag.accepts(bag.getKind(), source.getItemId())
                            || !canTransferPet(chr, source)) continue;
                    short slot = source.getPosition();
                    if (slot <= 0 || slot > inv.getSlotLimit() || inv.getItem(slot) != source) continue;

                    short quantity = source.getQuantity();
                    Item stored = copyWithQuantity(source, quantity);
                    if (stored == null) {
                        c.sendPacket(PacketCreator.showItemUnavailable());
                        continue;
                    }
                    if (!bag.store(stored)) continue;
                    moves.add(new AutoMove(slot, source, stored));
                    InventoryManipulator.removeFromSlot(c, type, slot, quantity, true, false);
                }
                if (!moves.isEmpty()) bag.save();
                committed = true;
                return moves.size();
            } finally {
                if (!committed && !moves.isEmpty()) {
                    List<ModifyInventory> undo = new ArrayList<>(moves.size());
                    for (AutoMove move : moves) {
                        bag.takeOut(move.stored().getPosition());
                        Item source = move.source();
                        source.setQuantity(move.stored().getQuantity());
                        boolean removed = inv.getItem(move.slot()) == null;
                        if (removed) inv.addItemAt(move.slot(), source);
                        undo.add(new ModifyInventory(removed ? 0 : 1, source));
                    }
                    // 先还原全部原件，再分批通知，避免大量装备明细挤入同一包。
                    for (int i = 0; i < undo.size(); i += 32) {
                        c.sendPacket(PacketCreator.modifyInventory(true, undo.subList(i, Math.min(i + 32, undo.size()))));
                    }
                }
            }
        } finally {
            inv.unlockInventory();
        }
    }

    private static void sendSnapshot(Client c, StorageBag bag) {
        c.sendPacket(PacketCreator.bagWindowSnapshot(bag.getKind(), bag.getSlotLimit(),
                bag.getItems(), bag.isAtLimit()));
    }

    // DEPOSIT / AUTO / MERGE 的 finally 已完成内存还原，分类锁仍由本请求持有。
    private static void rejectAfterRollback(Client c, StorageBag bag, int action, RuntimeException failure) {
        log.error(I18nUtil.getLogMessage("BagWindowHandler.rollback", action, bag.getCharacterId(), bag.getKind()), failure);
        c.sendPacket(PacketCreator.showItemUnavailable());
        c.sendPacket(PacketCreator.enableActions());
        sendSnapshot(c, bag);
        // StorageBag.save 将 SQLException 包装为 RuntimeException。其余异常继续交由上层报告。
        if (!(failure.getCause() instanceof SQLException)) throw failure;
    }

    @Override
    public final void handlePacket(InPacket p, Client c) {
        if (p.available() < 2) {
            c.sendPacket(PacketCreator.enableActions());
            return;
        }
        final byte action = p.readByte();
        final byte bagKind = p.readByte();
        final Character chr = c.getPlayer();
        if (chr == null || bagKind < 0 || bagKind >= StorageBag.KINDS) {
            c.sendPacket(PacketCreator.enableActions());
            return;
        }
        final int charId = chr.getId();
        final InventoryType invType = StorageBag.kindToInventoryType(bagKind);

        // === P0 修复：整个 load→mod→save 在同一个共享锁内完成 ===
        final Lock lock = StorageBag.lockFor(charId, bagKind);
        lock.lock();
        try {
            StorageBag bag;
            try {
                bag = StorageBag.load(charId, bagKind);
            } catch (RuntimeException e) {
                log.error("[StorageBag] load failed char={} kind={}", charId, bagKind, e);
                chr.dropMessage(1, I18nUtil.getMessage("BagWindowHandler.loadRejected"));
                c.sendPacket(PacketCreator.enableActions());
                return;
            }
            // 独立上限：从 bag 实例读（DAO 已加载），不再继承主背包 slotLimit。
            final int slotLimit = bag.getSlotLimit();

            boolean changed = false;
            switch (action) {
                case 0: // OPEN —— 只回快照（行为保持）
                    break;
                case 1: { // WITHDRAW，旧包可省略数量和目标格。
                    int bytes = p.available();
                    if (bytes != 2 && bytes != 4 && bytes != 6) break;
                    short bagSlot = p.readShort();
                    short qty = p.available() >= 2 ? p.readShort() : 0;
                    short target = p.available() >= 2 ? p.readShort() : -1;
                    try {
                        placeInInventory(c, chr, bag, bagSlot, qty, target);
                    } catch (RuntimeException failure) {
                        rejectAfterRollback(c, bag, action, failure);
                        return;
                    }
                    break;
                }
                case 2: { // DEPOSIT。分类与角色背包一一对应，不再跨栏套用旧槽号。
                    // 兼容三种无校验尾的旧格式。带校验尾时要求 ID 和原数量同时完整。
                    int bytes = p.available();
                    if (bytes != 2 && bytes != 4 && bytes != 6 && bytes != 12) break;
                    short invSlot = p.readShort();
                    short quantity = p.available() >= 2 ? p.readShort() : 0;
                    short target = p.available() >= 2 ? p.readShort() : -1;
                    ExpectedSource expected = bytes == 12 ? new ExpectedSource(p.readInt(), p.readShort()) : null;
                    try {
                        deposit(c, chr, bag, invType, invSlot, quantity, target, expected);
                    } catch (RuntimeException failure) {
                        rejectAfterRollback(c, bag, action, failure);
                        return;
                    }
                    break;
                }
                case 3: { // MERGE 按当前角色上限合并；无变化时不写库。
                    ItemInformationProvider ii = ItemInformationProvider.getInstance();
                    boolean safe;
                    try {
                        safe = bag.mergeAndSave(id -> ii.getSlotMax(c, id));
                    } catch (RuntimeException failure) {
                        rejectAfterRollback(c, bag, action, failure);
                        return;
                    }
                    if (!safe) chr.dropMessage(1, I18nUtil.getMessage("BagWindowHandler.mergeUnsafe"));
                    break;
                }
                case 4: { // MOVE：调整袋内顺序 from → to（行为保持）
                    if (p.available() < 4) break;
                    short from = p.readShort();
                    short to = p.readShort();
                    bag.move(from, to);
                    changed = true;
                    break;
                }
                case 5: { // AUTO 在背包锁内只保存一次。
                    int moved;
                    try {
                        moved = collect(c, chr, bag, invType);
                    } catch (RuntimeException failure) {
                        rejectAfterRollback(c, bag, action, failure);
                        return;
                    }
                    chr.dropMessage(1, "自动收集完成，共移入 " + moved + " 件。");
                    log.info("[StorageBag] AUTO char={} kind={} moved={} limit={}", charId, bagKind, moved, slotLimit);
                    break;
                }
                case 6: // 2026-12-01 SORT：按 itemId 排序当前标签格子内道具（move 语义）
                    if (bag.sort()) {
                        changed = true;
                        log.info("[StorageBag] SORT char={} kind={} items={}", charId, bagKind, bag.getItems().size());
                    }
                    break;
                case 7: { // 2026-12-01 EXPAND：扣 1000 点券 +5 格 + DB 持久化，失败原子回滚
                    if (p.available() != 0 && (p.available() != 2 || p.readShort() != slotLimit)) break;
                    final CashShop cs = chr.getCashShop();
                    // 硬顶：与 Character.canGainSlots 同口径（配置 inventory_slot_limit，缺省 96）。
                    short configured = GameConfig.getServerShort("inventory_slot_limit");
                    final int hardCap = configured > 0 ? configured : 96;
                    if (slotLimit + EXPAND_DELTA > hardCap) {
                        chr.dropMessage(1, "收纳空间已达上限。");
                        log.warn("[StorageBag] EXPAND capped char={} kind={} limit={} cap={}",
                                charId, bagKind, slotLimit, hardCap);
                        break;
                    }
                    if (cs.getCash(CashShop.NX_CREDIT) < EXPAND_COST) {
                        chr.dropMessage(1, "点券不足。");
                        break;
                    }
                    // 先扣点券，再扩上限+DB 持久化；持久化失败则回滚点券（同一锁内，原子）。
                    cs.gainCash(CashShop.NX_CREDIT, -EXPAND_COST);
                    if (!bag.expand(EXPAND_DELTA, slotLimit + EXPAND_DELTA)) {
                        cs.gainCash(CashShop.NX_CREDIT, EXPAND_COST); // 回滚点券
                        chr.dropMessage(1, "扩展失败，请稍后重试。");
                        log.warn("[StorageBag] EXPAND persist failed, rolled back NX char={} kind={}",
                                charId, bagKind);
                        break;
                    }
                    // 点券与上限都随 chr.saveCharToDB() 一并落库（Character.java:8691 cashShop.save）。
                    chr.saveCharToDB();
                    changed = true; // 下发新 slotLimit 快照
                    chr.dropMessage(1, "扩展成功，当前 " + bag.getSlotLimit() + " 格。");
                    log.info("[StorageBag] EXPAND ok char={} kind={} cost={} limit={}",
                            charId, bagKind, EXPAND_COST, bag.getSlotLimit());
                    break;
                }
                case 8: {
                    if (p.available() != 2 && p.available() != 4) break;
                    short bagSlot = p.readShort();
                    short qty = p.available() == 2 ? p.readShort() : 0;
                    StageDrop drop;
                    try {
                        drop = prepareStageDrop(c, chr, bag, bagSlot, qty);
                    } catch (RuntimeException failure) {
                        rejectAfterRollback(c, bag, action, failure);
                        return;
                    }
                    if (drop == null) break;
                    short amount = drop.item().getQuantity();
                    try {
                        drop.map().spawnItemDrop(chr, chr, drop.item(), drop.origin(), true, true);
                    } catch (RuntimeException failure) {
                        // 地图先注册对象再广播。抛错时物品可能已被拾取，不能仅凭查不到对象就再次发放。
                        log.error(I18nUtil.getLogMessage("BagWindowHandler.dropUncertain", charId, bagKind, bagSlot,
                                drop.item().getItemId(), amount, drop.map().getId()), failure);
                        chr.dropMessage(1, I18nUtil.getMessage("BagWindowHandler.dropUncertain"));
                        c.sendPacket(PacketCreator.enableActions());
                        sendSnapshot(c, bag);
                        throw failure;
                    }
                    break;
                }
                default:
                    c.sendPacket(PacketCreator.enableActions());
                    return;
            }

            if (changed) {
                bag.save();
            }
            // 快照末尾追加 atLimit 标志（旧客户端只读到 items，忽略多余字节 → 零回归）。
            sendSnapshot(c, bag);
            log.info("[StorageBag] action={} kind={} char={} items={} limit={}",
                    action, bagKind, charId, bag.getItems().size(), bag.getSlotLimit());
        } finally {
            lock.unlock();
        }
    }
}
