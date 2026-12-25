package org.gms.service;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Stat;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ItemFactory;
import org.gms.client.inventory.TradeOffer;
import org.gms.client.inventory.manipulator.DropCapacity;
import org.gms.client.inventory.manipulator.KarmaManipulator;
import org.gms.constants.id.ItemId;
import org.gms.constants.inventory.ItemConstants;
import org.gms.dao.model.GeneratedId;
import org.gms.dao.model.StoreRow;
import org.gms.server.ItemInformationProvider;
import org.gms.service.persistence.DueyDataService;
import org.gms.util.Pair;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** 快递的收发均作为角色存档中的一笔交付。只在事务确认成功后更新在线背包和余额。 */
public final class DueySettlement implements InventorySettlement {
    public enum Result { OK, UNKNOWN, UNIQUE, FULL }

    private final Character owner;
    private final long balance;
    private final long after;
    private final InventoryTransfer transfer;
    private final Parcel incoming;
    private final Dispatch outgoing;
    private boolean checked;
    private boolean written;
    private boolean completed;

    private DueySettlement(Character owner, long delta, InventoryTransfer transfer, Parcel incoming, Dispatch outgoing) {
        this.owner = owner;
        this.balance = owner.getMeso();
        this.after = Math.addExact(balance, delta);
        this.transfer = transfer;
        this.incoming = incoming;
        this.outgoing = outgoing;
    }

    public static Timestamp cutoff() {
        Calendar now = Calendar.getInstance();
        now.add(Calendar.DATE, -30);
        return new Timestamp(now.getTimeInMillis());
    }

    static Timestamp sentTime(long now) {
        return new Timestamp(now - Math.floorMod(now, 1000L));
    }

    private static boolean arrived(StoreRow header) throws SQLException {
        Timestamp sent = header.getTimestamp("Timestamp");
        int type = header.getInt("Type");
        return sent != null && !sent.before(cutoff()) && (type == 0 || type == 1)
                && sent.getTime() <= System.currentTimeMillis();
    }

    private static boolean validItem(Item item) {
        return item != null && item.getItemId() > 0 && item.getQuantity() > 0
                && (item.getExpiration() == -1 || item.getExpiration() > System.currentTimeMillis());
    }

    /** 预览与结算均先按收件人加锁。两个事务之间可能有并发取件或编辑，结算会重读全部列。 */
    private record Parcel(int id, StoreRow header, List<StoreRow> rows, Item item) {
        static Parcel read(int id, int receiver) throws SQLException {
            try (var store = DueyDataService.open();
                 var tx = new CharacterDataStore.SaveTransaction(store.connection())) {
                StoreRow header = store.lockPackage(id, receiver);
                if (header == null || !arrived(header)) return null;
                var con = store.connection();
                var manifest = store.lockContents(id);
                if (manifest.size() > 1) return null;
                var items = ItemFactory.DUEY.loadItems(con, id, false);
                if (items.size() != manifest.size()) return null;
                Item item = null;
                if (!items.isEmpty()) {
                    item = items.getFirst().getLeft();
                    // 离线写入的装备在加载时可能首次登记实例；以登记后的受锁记录为准。
                    if (item instanceof Equip) manifest = store.lockContents(id);
                    if (manifest.size() != 1 || !validItem(item)) return null;
                    StoreRow r = manifest.getFirst();
                    int tab = item.getInventoryType().getType();
                    int storedTab = r.getInt("inventorytype");
                    // 旧发件逻辑将普通物品存为 2、宠物存为 3；入包依模板确定背包。
                    if (tab < 1 || tab > 5 || (tab == 1) != (item instanceof Equip)
                            || storedTab != tab && storedTab != item.getItemType()
                            || r.getInt("itemid") != item.getItemId() || r.getInt("quantity") != item.getQuantity()
                            || r.getInt("petid") != item.getPetId()
                            || (item.getPetId() != -1 && item.getQuantity() != 1)
                            || (tab == 1) != (r.getObject("inventoryequipmentid") != null)
                            || r.getLong("instance_id") != item.getEquipmentInstanceId()) return null;
                }
                long coins = header.getLong("Mesos");
                if (coins < 0 || (coins == 0 && item == null)) return null;
                tx.commit();
                return new Parcel(id, header, manifest, item);
            }
        }

        void verify(Connection con, int receiver) throws SQLException {
            var store = DueyDataService.using(con);
            if (!header.equals(store.lockPackage(id, receiver)) || !arrived(header)
                    || item != null && !validItem(item)) throw new SQLException();
            ItemContainerVersion.invalidate(con, ItemFactory.DUEY, id);
            if (!rows.equals(store.lockContents(id))) throw new SQLException();
        }
    }

    public static Result claim(Client client, int id) throws SQLException {
        Character chr = client.getPlayer();
        if (id <= 0 || chr == null) return Result.UNKNOWN;
        synchronized (chr) {
            if (!chr.readyForSlotPurchase() || chr != client.getPlayer()) return Result.UNKNOWN;
            Parcel parcel = Parcel.read(id, chr.getId());
            if (parcel == null) return Result.UNKNOWN;
            long coins = parcel.header.getLong("Mesos");
            if (chr.getMeso() < 0 || chr.getMeso() > Long.MAX_VALUE - coins) return Result.UNKNOWN;
            Item item = parcel.item;
            InventoryTransfer transfer = null;
            if (item != null) {
                var plan = DropCapacity.plan(client, List.of(item));
                if (plan == null) {
                    return chr.canHoldUniques(List.of(item.getItemId())) ? Result.FULL : Result.UNIQUE;
                }
                transfer = InventoryTransfer.receive(plan);
                if (transfer == null) return Result.UNKNOWN;
            }
            return new DueySettlement(chr, coins, transfer, parcel, null).submit() ? Result.OK : Result.UNKNOWN;
        }
    }

    /** 丢弃和过期清理都使用收件人限定的行锁。后台扫描只提供候选，不作为删除依据。 */
    public static boolean discard(int id, int receiver, Timestamp expiredBefore) throws SQLException {
        if (id <= 0 || receiver <= 0) return false;
        try (var store = DueyDataService.open();
             var tx = new CharacterDataStore.SaveTransaction(store.connection())) {
            StoreRow header = store.lockPackage(id, receiver);
            if (header == null || (expiredBefore != null
                    && !header.getTimestamp("Timestamp").before(expiredBefore))) return false;
            ItemContainerVersion.invalidate(store.connection(), ItemFactory.DUEY, id);
            var rows = store.lockContents(id);
            if (rows.size() > 1) return false;
            int expected = rows.isEmpty() ? 0 : rows.getFirst().getObject("inventoryequipmentid") == null ? 1 : 2;
            store.consume(id, receiver, expected);
            tx.commit();
            return true;
        }
    }

    /** 所有发送入口均一次提交包裹与附件，不能先暴露一个尚未放入物品的包裹。 */
    private static void create(Connection con, int receiver, String sender, long coins,
                               String message, boolean quick, Item item) throws SQLException {
        if (con.getAutoCommit() || receiver <= 0 || coins < 0 || (coins == 0 && item == null)) throw new SQLException();
        var key = new GeneratedId();
        // dueypackages.Timestamp 只有秒精度。显式向下取整，避免 MySQL 把 .500 以后
        // 的即时投递舍入到下一秒，收件后立即领取被误判为尚未送达。
        if (DueyDataService.using(con).createPackageInsertDueypackages(receiver, sender, coins,
                sentTime(System.currentTimeMillis()), message, quick ? 1 : 0, key) != 1) throw new SQLException();
        int id = Math.toIntExact(key.required());
        if (id <= 0) throw new SQLException();
        if (item != null) {
            if (!validItem(item)) throw new SQLException();
            ItemFactory.DUEY.receive(item, id);
            ItemFactory.DUEY.saveItems(List.of(new Pair<>(item, item.getInventoryType())), id, con);
        }
    }

    public static void issue(Item item, long coins, String sender, int receiver) throws SQLException {
        try (var store = DueyDataService.open();
             var tx = new CharacterDataStore.SaveTransaction(store.connection())) {
            Item copy = item == null ? null : InventoryTransfer.copy(item);
            if (item != null && copy == null) throw new SQLException();
            create(store.connection(), receiver, sender, coins, null, false, copy);
            tx.commit();
        }
    }

    private record Dispatch(int receiver, long coins, String message, boolean quick, TradeOffer offered,
                            List<DropCapacity.Placement> debits) {
        boolean valid() {
            if (offered != null && !offered.current()) return false;
            for (var debit : debits) {
                Item prev = debit.previous();
                if (debit.inventory().getItem(debit.slot()) != prev || prev.getQuantity() != debit.initial()
                        || !validItem(prev)) return false;
            }
            return true;
        }

        boolean project(List<Pair<Item, InventoryType>> saved) {
            for (var debit : debits) {
                if (!saved.removeIf(entry -> entry.getLeft() == debit.previous())) return false;
                if (debit.quantity() > 0) {
                    Item rest = InventoryTransfer.copy(debit.previous());
                    if (rest == null) return false;
                    rest.setQuantity(debit.quantity());
                    saved.add(new Pair<>(rest, debit.inventory().getType()));
                }
            }
            return true;
        }
    }

    public static boolean send(Character chr, byte tab, short slot, short amount, long coins,
                               long cost, String message, int receiver, boolean quick) {
        synchronized (chr) {
            if (!chr.readyForSlotPurchase() || receiver <= 0 || chr.getId() == receiver || coins < 0
                    || cost < coins || cost > chr.getMeso() || tab < 0 || tab > 5) return false;
            var debits = new ArrayList<DropCapacity.Placement>();
            TradeOffer offered = null;
            if (tab > 0) {
                var bag = chr.getInventory(InventoryType.getByType(tab));
                Item item = bag.getItem(slot);
                if (item == null || item.isUntradeable() || ItemInformationProvider.getInstance().isUnmerchable(item.getItemId())
                        || (ItemConstants.isRechargeable(item.getItemId()) && amount != item.getQuantity())
                        || (item instanceof Equip || item.getPetId() != -1) && (amount != 1 || item.getQuantity() != 1)) {
                    return false;
                }
                offered = TradeOffer.create(bag, item, amount, (byte) 1);
                if (offered == null) return false;
                short left = (short) (item.getQuantity() - amount);
                debits.add(new DropCapacity.Placement(bag, slot, item, left == 0 ? null : item, left));
            } else if (coins == 0) {
                return false;
            }
            if (quick) {
                var cash = chr.getInventory(InventoryType.CASH);
                Item ticket = cash.findById(ItemId.QUICK_DELIVERY_TICKET);
                if (ticket == null || ticket.getQuantity() < 1
                        || !debits.isEmpty() && debits.getFirst().previous() == ticket) return false;
                short left = (short) (ticket.getQuantity() - 1);
                debits.add(new DropCapacity.Placement(cash, ticket.getPosition(), ticket, left == 0 ? null : ticket, left));
            }
            var transfer = InventoryTransfer.receive(debits);
            var outgoing = new Dispatch(receiver, coins, message, quick, offered, debits);
            return transfer != null && new DueySettlement(chr, -cost, transfer, null, outgoing).submit();
        }
    }

    private boolean submit() {
        if (!matches(owner) || !owner.saveInventory(this) && !completed) return false;
        try {
            if (transfer != null) transfer.notifyPlayer(owner);
            if (balance != after) owner.updateSingleStat(Stat.MESO, owner.getMeso());
        } catch (RuntimeException failure) {
            // 提交后的通知异常不能退回物品或重新扣费。旧会话需重连取得权威数据。
            owner.requireInventoryReload();
            throw failure;
        }
        return true;
    }

    @Override
    public long nextBalance() {
        return after;
    }

    @Override
    public boolean matches(Character chr) {
        if (completed || owner != chr || owner.getMeso() != balance || balance < 0 || after < 0
                || (transfer != null && !transfer.valid())) return false;
        if (outgoing != null) return outgoing.valid();
        Item item = incoming.item;
        return item == null || validItem(item) && (!ItemInformationProvider.getInstance().isPickupRestricted(item.getItemId())
                || !owner.haveItemWithId(item.getItemId(), true));
    }

    @Override
    public void beforeSave(Connection con) throws SQLException {
        if (checked || con.getAutoCommit() || !matches(owner)) throw new SQLException();
        if (incoming != null) incoming.verify(con, owner.getId());
        checked = true;
    }

    @Override
    public boolean project(List<Pair<Item, InventoryType>> saved) {
        if (!checked || !matches(owner)) return false;
        if (outgoing != null) return outgoing.project(saved);
        return transfer == null || transfer.project(saved);
    }

    @Override
    public void write(Connection con, Character chr) throws SQLException {
        if (!checked || written || !matches(chr)) throw new SQLException();
        if (incoming != null) {
            // 装备由 ItemFactory 投影时按实例精确移交，普通堆叠仍在包裹内。
            int expected = incoming.item == null || incoming.item instanceof Equip ? 0 : 1;
            DueyDataService.using(con).consume(incoming.id, chr.getId(), expected);
        } else {
            Item item = outgoing.offered == null ? null : InventoryTransfer.copy(outgoing.offered.item());
            if (outgoing.offered != null && item == null) throw new SQLException();
            if (item != null) KarmaManipulator.toggleKarmaFlagToUntradeable(item);
            create(con, outgoing.receiver, chr.getName(), outgoing.coins, outgoing.message, outgoing.quick, item);
        }
        if (!matches(chr)) throw new SQLException();
        written = true;
    }

    @Override
    public boolean complete(Character chr) {
        if (!written || !matches(chr) || (transfer != null && !transfer.apply(() -> matches(chr)))) return false;
        completed = true;
        return true;
    }
}
