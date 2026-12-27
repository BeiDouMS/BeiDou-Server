/*
	This file is part of the OdinMS Maple Story Server
    Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
		       Matthias Butz <matze@odinms.de>
		       Jan Christian Meyer <vimes@odinms.de>

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as
    published by the Free Software Foundation version 3 as published by
    the Free Software Foundation. You may not use, modify or distribute
    this program under any other version of the GNU Affero General Public
    License.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/
package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ModifyInventory;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.constants.id.ItemId;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.net.server.Server;
import org.gms.server.ItemInformationProvider;
import org.gms.server.ItemInformationProvider.RewardItem;
import org.gms.util.PacketCreator;
import org.gms.util.Pair;
import org.gms.util.Randomizer;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** USE_ITEM_REWARD 只处理有奖励表的消耗品。普通药水仍走 USE_ITEM。 */
public final class ItemRewardHandler extends AbstractPacketHandler {
    record Request(short slot, int itemId) {}
    record Prize(int itemId, int count, int stackMax, long expiration, short flags, Supplier<Item> factory) {
        boolean validFor(Inventory target) {
            return standalone(itemId) && ItemConstants.getInventoryType(itemId) == target.getType()
                    && count > 0 && count <= Short.MAX_VALUE && stackMax > 0 && stackMax <= Short.MAX_VALUE
                    && (!ItemConstants.isRechargeable(itemId) || count <= stackMax);
        }
    }

    // 这些奖励还需要独立宠物、婚姻、贺卡或机器人实体，不能只创建一个普通 Item。
    private static boolean standalone(int id) {
        return id >= 1_000_000 && id < 6_000_000 && !ItemConstants.isPet(id)
                && !ItemId.isWeddingRing(id) && !ItemId.isWeddingToken(id)
                && !ItemConstants.isNewYearCardEtc(id) && !ItemConstants.isAndroid(id);
    }

    enum Result { INVALID, FULL, GRANTED }

    static Request read(InPacket packet) {
        // 083 客户端 UseItemRewardPacket 无时间戳。扩容后 128–192 格不得截断为 byte。
        if (packet.available() != Short.BYTES + Integer.BYTES) return null;
        short slot = packet.readShort();
        int id = packet.readInt();
        return slot > 0 && id / 1_000_000 == 2 ? new Request(slot, id) : null;
    }

    @Override
    public void handlePacket(InPacket packet, Client client) {
        open(client, read(packet));
    }

    static boolean toolGift(int id) {
        return id == 2028093 || id == 2290803 || (id >= 2028158 && id <= 2028160);
    }

    static void open(Client client, Request request) {
        boolean acquired = false;
        try {
            if (request == null || !(acquired = client.tryacquireClient())) return;
            Character chr = client.getPlayer();
            if (chr == null || !chr.isAlive()) return;
            Inventory use = chr.getInventory(InventoryType.USE);
            Item box = use.getItem(request.slot());
            if (!validSource(use, request, box)) return;

            ItemInformationProvider info = ItemInformationProvider.getInstance();
            Pair<Integer, List<RewardItem>> table = info.getItemReward(request.itemId());
            if (table == null || table.getLeft() <= 0) return;
            long now = currentServerTime();
            Draw draw = draw(use, request, box, chr.getInventory(InventoryType.EQUIPPED), table.getRight(),
                    row -> offer(client, chr, info, row, now),
                    prize -> client.getPlayer() == chr && InventoryManipulator.checkSpace(client,
                            prize.itemId(), prize.count(), ""),
                    Randomizer::nextInt, changes -> client.sendPacket(PacketCreator.modifyInventory(true, changes)));
            RewardItem reward = draw.reward();
            if (draw.result() == Result.FULL) {
                client.sendPacket(PacketCreator.getShowInventoryFull());
            } else if (draw.result() == Result.GRANTED && toolGift(request.itemId())) {
                EnhanceHandler.persistInventory(chr, (byte) 0);
                chr.message("获得 " + info.getName(reward.itemid) + " ×" + reward.quantity + "。");
            } else if (draw.result() == Result.GRANTED && reward.worldmsg != null && !reward.worldmsg.isBlank()) {
                int id = reward.itemid;
                String message = reward.worldmsg.replace("/name", chr.getName()).replace("/item", info.getName(id));
                Server.getInstance().broadcastMessage(client.getWorld(), PacketCreator.serverNotice(6, message));
            }
        } finally {
            if (acquired) client.releaseClient();
            client.enableActions();
        }
    }

    static RewardItem select(List<RewardItem> table, int roll) {
        if (roll < 0) return null;
        for (RewardItem row : table) {
            if (row.prob < 0) return null;
            if (roll < row.prob) return row;
            roll -= row.prob;
        }
        return null;
    }

    private static boolean validSource(Inventory use, Request request, Item box) {
        return box != null && request.slot() > 0 && request.slot() <= use.getSlotLimit()
                && box.getPosition() == request.slot() && box.getItemId() == request.itemId() && box.getQuantity() > 0
                && (!toolGift(request.itemId()) || AnvilUse.usable(box, System.currentTimeMillis()))
                && (box.getExpiration() <= 0 || box.getExpiration() > System.currentTimeMillis());
    }

    record Offer(Inventory target, Prize prize, boolean unique) {}
    record Draw(Result result, RewardItem reward) {}

    private static Offer offer(Client client, Character chr, ItemInformationProvider info, RewardItem row, long now) {
        int id = row.itemid;
        if (!info.itemExists(id)) return null;
        InventoryType type = ItemConstants.getInventoryType(id);
        boolean equipment = type == InventoryType.EQUIP;
        // 现金戒指可能要求双方关联的 Ring 记录，奖励表没有搭档信息。
        if (equipment && (info.getEquipStats(id) == null || (id / 10_000 == 111 && info.isCash(id)))) return null;
        int stackMax = equipment ? 1 : info.getSlotMax(client, id);
        short flags = info.isAccountRestricted(id) ? ItemConstants.ACCOUNT_SHARING : 0;
        long expiry = row.period > 0 ? now + TimeUnit.HOURS.toMillis(row.period) : -1;
        // 遍历时只读模板，命中且能发放后才构造装备。
        Prize prize = new Prize(id, row.quantity, stackMax, expiry, flags,
                () -> equipment ? info.getEquipById(id) : new Item(id, (short) 0, (short) 1));
        return new Offer(chr.getInventory(type), prize, info.isPickupRestricted(id));
    }

    static Draw draw(Inventory use, Request request, Item box, Inventory equipped, List<RewardItem> rows,
                     Function<RewardItem, Offer> resolve, Predicate<Prize> hasSpace, IntUnaryOperator random,
                     Consumer<List<ModifyInventory>> publish) {
        Map<InventoryType, Inventory> bags = new EnumMap<>(InventoryType.class);
        bags.put(InventoryType.USE, use);
        Map<RewardItem, Offer> offers = new IdentityHashMap<>();
        int total = 0;
        for (RewardItem row : rows) {
            if (row.prob == 0) continue;
            if (row.prob < 0 || row.prob > Integer.MAX_VALUE - total || !standalone(row.itemid)
                    || row.quantity <= 0 || row.period < -1) return new Draw(Result.INVALID, null);
            Offer offer = resolve.apply(row);
            if (offer == null || !offer.prize().validFor(offer.target())) return new Draw(Result.INVALID, null);
            bags.put(offer.target().getType(), offer.target());
            if (offer.unique() && offer.target().getType() == InventoryType.EQUIP) {
                if (equipped == null) return new Draw(Result.INVALID, null);
                bags.put(InventoryType.EQUIPPED, equipped);
            }
            offers.put(row, offer);
            total += row.prob;
        }
        if (total == 0) return new Draw(Result.INVALID, null);

        // 所有正权项各自试放，绝不删项、改权重或提前掷骰。按背包枚举顺序持锁直到发放。
        List<Inventory> ordered = List.copyOf(bags.values());
        int held = 0;
        try {
            for (Inventory inv : ordered) {
                inv.lockInventory();
                held++;
            }
            if (use.getItem(request.slot()) != box || !validSource(use, request, box)) return new Draw(Result.INVALID, null);
            for (Offer offer : offers.values()) {
                Prize prize = offer.prize();
                Inventory target = offer.target();
                if (offer.unique() && (prize.count() > 1 || target.findById(prize.itemId()) != null
                        || (target.getType() == InventoryType.EQUIP && equipped.findById(prize.itemId()) != null))) {
                    return new Draw(Result.FULL, null);
                }
                if (!hasSpace.test(prize) || layout(box, target, prize) == null) return new Draw(Result.FULL, null);
            }
            RewardItem chosen = select(rows, random.applyAsInt(total));
            Offer selected = offers.get(chosen);
            if (selected == null) return new Draw(Result.INVALID, null);
            Result result = grantLocked(use, box, selected.target(), selected.prize(), publish);
            return new Draw(result, result == Result.GRANTED ? chosen : null);
        } finally {
            while (held > 0) ordered.get(--held).unlockInventory();
        }
    }

    static Result exchange(Inventory use, Request request, Item box, Inventory target, Prize prize,
                           BooleanSupplier hasSpace, Consumer<List<ModifyInventory>> publish) {
        RewardItem row = new RewardItem();
        row.itemid = prize.itemId();
        row.quantity = (short) prize.count();
        row.prob = 1;
        return draw(use, request, box, null, List.of(row), ignored -> new Offer(target, prize, false),
                ignored -> hasSpace.getAsBoolean(), bound -> 0, publish).result();
    }

    private record Merge(Item item, short quantity) {}
    private record Layout(int remaining, int perSlot, int needed, List<Merge> merges) {}

    private static Layout layout(Item box, Inventory target, Prize prize) {
        // 通用 checkSpace 不区分绑定标记、赠言和到期日。预检与实际落格使用同一个算法。
        int remaining = prize.count();
        boolean equipment = target.getType() == InventoryType.EQUIP;
        boolean ammo = ItemConstants.isRechargeable(prize.itemId());
        List<Merge> merges = new ArrayList<>();
        if (!equipment && !ammo) {
            for (Item stack : target.listById(prize.itemId())) {
                if (stack == box || stack.getFlag() != prize.flags() || !"".equals(stack.getOwner())
                        || !"".equals(stack.getGiftFrom())
                        || stack.getExpiration() != prize.expiration() || stack.getPetId() != -1) continue;
                int amount = Math.min(remaining, prize.stackMax() - stack.getQuantity());
                if (amount <= 0) continue;
                merges.add(new Merge(stack, (short) (stack.getQuantity() + amount)));
                remaining -= amount;
                if (remaining == 0) break;
            }
        }
        // 飞镖和子弹须整组独占一格。超出当前角色的单格上限已在 validFor 拒绝。
        int perSlot = equipment ? 1 : prize.stackMax();
        int needed = (remaining + perSlot - 1) / perSlot;
        return needed > target.getNumFreeSlot() ? null : new Layout(remaining, perSlot, needed, merges);
    }

    private static Result grantLocked(Inventory use, Item box, Inventory target, Prize prize,
                                      Consumer<List<ModifyInventory>> publish) {
        Layout layout = layout(box, target, prize);
        if (layout == null) return Result.FULL;
        int remaining = layout.remaining();
        int perSlot = layout.perSlot();
        boolean equipment = target.getType() == InventoryType.EQUIP;
        List<Merge> merges = layout.merges();
        List<Item> additions = new ArrayList<>(layout.needed());
        for (short slot = 1; remaining > 0 && slot <= target.getSlotLimit(); slot++) {
            if (target.getItem(slot) != null) continue;
            Item item = prize.factory().get();
            if (item == null || item.getItemId() != prize.itemId() || equipment != (item instanceof Equip)
                    || item.getPetId() != -1 || (item instanceof Equip equip && equip.getRingId() != -1)) {
                return Result.INVALID;
            }
            // Equip.setFlag 与 Item.setFlag 的行为不同，显式叠加账号共享位且保留模板原标志。
            if (prize.flags() != 0) item.setFlag((short) (item.getFlag() | prize.flags()));
            item.setQuantity((short) Math.min(remaining, perSlot));
            item.setExpiration(prize.expiration());
            item.setPosition(slot);
            additions.add(item);
            remaining -= item.getQuantity();
        }
        if (remaining != 0) return Result.FULL;

        // 物品对象和目标格全部就绪后才落位。局部插入异常时撤回本次新增，原堆与盒子均未修改。
        try {
            for (Item item : additions) target.addItemAt(item.getPosition(), item);
        } catch (RuntimeException failure) {
            for (Item item : additions) {
                if (target.getItem(item.getPosition()) == item) target.removeSlot(item.getPosition());
            }
            throw failure;
        }
        for (Merge merge : merges) merge.item().setQuantity(merge.quantity());
        use.removeItem(box.getPosition());
        List<ModifyInventory> changes = new ArrayList<>();
        for (Merge merge : merges) changes.add(new ModifyInventory(1, merge.item()));
        for (Item item : additions) changes.add(new ModifyInventory(0, item));
        changes.add(new ModifyInventory(box.getQuantity() == 0 ? 3 : 1, box));
        publish.accept(changes);
        return Result.GRANTED;
    }
}
