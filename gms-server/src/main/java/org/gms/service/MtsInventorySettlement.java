package org.gms.service;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Stat;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.TradeOffer;
import org.gms.client.inventory.manipulator.DropCapacity;
import org.gms.client.inventory.manipulator.KarmaManipulator;
import org.gms.constants.inventory.ItemConstants;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.MtsPurchaseMapper;
import org.gms.dao.mapper.persistence.MTSDataMapper.Listing;
import org.gms.dao.model.StoreRow;
import org.gms.net.server.coordinator.session.SessionCoordinator;
import org.gms.server.ItemInformationProvider;
import org.gms.service.persistence.MTSDataService;
import org.gms.util.Pair;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * 普通物品上架和领取复用角色存档。金币、背包版本、明细和挂单只有一个提交点。
 * 原协议没有请求流水号。上架要求格内原数量仍等于请求快照，领取按挂单号一次销账。
 */
public final class MtsInventorySettlement implements InventorySettlement {
    private static final int FEE = 5000;
    public static final int MAX_LISTINGS = 10;

    public record Delivery(int quantity, short slot) {}

    private record Actor(Client client, Character player, int account, int id) {
        static Actor current(Client client) {
            Character player = client.getPlayer();
            if (player == null || !player.readyForSlotPurchase()) return null;
            var actor = new Actor(client, player, client.getAccID(), player.getId());
            return actor.active() ? actor : null;
        }

        boolean active() {
            return account > 0 && id > 0 && Thread.holdsLock(player)
                    && client.getPlayer() == player && player.getClient() == client
                    && player.getId() == id && client.getAccID() == account && player.getAccountId() == account
                    && client.isSessionActive() && client.isLoggedIn() && player.isLoggedIn()
                    && client.getWorld() == player.getWorld() && player.getCashShop().isMts()
                    && SessionCoordinator.getInstance().onlineClient(account) == client;
        }

        boolean lock(Connection con) throws SQLException {
            return !con.getAutoCommit() && active() && Integer.valueOf(account).equals(
                    BorrowedMapper.call(con, MtsPurchaseMapper.class, m -> m.lockOwner(id)));
        }
    }

    private final Actor actor;
    private final long balance;
    private final InventoryTransfer transfer;
    private final TradeOffer offer;
    private final int price;
    private final StoreRow incoming;
    private final Item item;
    private final List<DropCapacity.Placement> destinations;
    private int listing;
    private boolean checked;
    private boolean written;
    private boolean completed;

    private MtsInventorySettlement(Actor actor, InventoryTransfer transfer, TradeOffer offer, int price,
                                   StoreRow incoming, Item item, List<DropCapacity.Placement> destinations, int listing) {
        this.actor = actor;
        this.balance = actor.player.getMeso();
        this.transfer = transfer;
        this.offer = offer;
        this.price = price;
        this.incoming = incoming;
        this.item = item;
        this.destinations = destinations;
        this.listing = listing;
    }

    public static boolean ordinary(int itemId) {
        return itemId >= 2_000_000 && itemId < 6_000_000 && !ItemConstants.isPet(itemId);
    }

    private static boolean unexpired(Item item) {
        return item.getExpiration() == -1 || item.getExpiration() > System.currentTimeMillis();
    }

    private static boolean sellable(Item item, int itemId, int original, int quantity) {
        if (item == null || item instanceof Equip || item.getItemId() != itemId || item.getQuantity() != original
                || item.getPetId() != -1 || item.getSN() != 0 || !unexpired(item) || item.isUntradeable()
                || item.getOwner() == null || item.getGiftFrom() == null || item.getFlag() < 0
                || (item.getFlag() & (ItemConstants.LOCK | ItemConstants.ACCOUNT_SHARING
                | ItemConstants.SANDBOX | ItemConstants.MERGE_UNTRADEABLE)) != 0
                || ItemConstants.isRechargeable(itemId) && quantity != original) return false;
        var info = ItemInformationProvider.getInstance();
        return info.itemExists(itemId) && !info.isUnmerchable(itemId);
    }

    /** 上架前只创建临时扣减计划，不持有背包锁执行 JDBC。成功返回已提交的挂单号。 */
    public static int list(Client client, int itemId, int slot, int original, int quantity, int price) {
        Character player = client.getPlayer();
        if (player == null || !ordinary(itemId) || slot < 1 || slot > Short.MAX_VALUE
                || original < 1 || original > Short.MAX_VALUE || quantity < 1 || quantity > original
                || MtsPurchaseService.cost(price) < 0) return 0;
        synchronized (player) {
            var actor = Actor.current(client);
            if (actor == null || actor.player != player || player.getMeso() < FEE) return 0;
            var bag = player.getInventory(ItemConstants.getInventoryType(itemId));
            MtsInventorySettlement settlement;
            bag.lockInventory();
            try {
                var source = bag.getItem((short) slot);
                if (!sellable(source, itemId, original, quantity) || source.getPosition() != slot) return 0;
                var offer = TradeOffer.create(bag, source, (short) quantity, (byte) 1);
                var transfer = InventoryTransfer.remove(bag, source, (short) quantity);
                if (offer == null || transfer == null) return 0;
                settlement = new MtsInventorySettlement(actor, transfer, offer, price, null, offer.item(), List.of(), 0);
            } finally {
                bag.unlockInventory();
            }
            return settlement.submit() ? settlement.listing : 0;
        }
    }

    /** 原挂单保留标志。只有已成交的买家消耗剪刀，撤回后取回原物。 */
    private static Item receipt(Actor actor, StoreRow row) throws SQLException {
        int id = row.getInt("itemid"), quantity = row.getInt("quantity"), flag = row.getInt("flag");
        if (!ordinary(id) || !ItemInformationProvider.getInstance().itemExists(id)
                || row.getInt("type") != ItemConstants.getInventoryType(id).getType()
                || row.getInt("seller") != actor.id || row.getInt("transfer") != 1
                || row.getInt("id") <= 0 || quantity <= 0 || quantity > Short.MAX_VALUE
                || flag < 0 || flag > Short.MAX_VALUE) return null;
        Item item = new Item(id, (short) 0, (short) quantity);
        item.setFlag((short) flag);
        item.setOwner(Objects.requireNonNullElse(row.getString("owner"), ""));
        item.setGiftFrom(row.getString("giftFrom"));
        item.setExpiration(row.getLong("expiration"));
        if (!unexpired(item)) return null;
        if (row.getObject("buyer_account") != null) {
            if (row.getInt("buyer_account") != actor.account || row.getInt("buyer_character") != actor.id
                    || row.getInt("sold_item") != id || row.getInt("sold_quantity") != quantity
                    || row.getInt("sold_price") != row.getInt("price")) return null;
            KarmaManipulator.toggleKarmaFlagToUntradeable(item);
        }
        return item;
    }

    /** 预读连接必须在进入存档前归还。结算在同一事务中加锁重读并比较所有列。 */
    public static Delivery claim(Client client, StoreRow preview) throws SQLException {
        Character player = client.getPlayer();
        if (player == null || preview == null) return null;
        synchronized (player) {
            var actor = Actor.current(client);
            if (actor == null || actor.player != player) return null;
            Item item = receipt(actor, preview);
            if (item == null) return null;
            var plan = DropCapacity.exchange(client, List.of(item), List.of());
            if (plan == null || plan.isEmpty()) return null;
            var transfer = InventoryTransfer.receive(plan);
            if (transfer == null) return null;
            var settlement = new MtsInventorySettlement(actor, transfer, null, 0,
                    preview, item, plan, preview.getInt("id"));
            return settlement.submit() ? new Delivery(item.getQuantity(), plan.getFirst().slot()) : null;
        }
    }

    /** 撤单、加入购物车都先锁住挂单，与购买的转移及购物车清理互斥。 */
    public static boolean changeListing(Client client, int listing, boolean cancel) throws SQLException {
        Character player = client.getPlayer();
        if (player == null || listing <= 0) return false;
        synchronized (player) {
            var actor = Actor.current(client);
            if (actor == null || actor.player != player) return false;
            try (var store = MTSDataService.open(); var tx = new CharacterDataStore.SaveTransaction(store.connection())) {
                if (!actor.lock(store.connection())) return false;
                if (cancel) {
                    if (store.handlePacketUpdateMtsItems(listing, actor.id) != 1) return false;
                    store.handlePacketDeleteMtsCart(listing);
                } else {
                    if (store.handlePacketSelectMtsItems3(listing, actor.id).isEmpty()
                            || !store.handlePacketSelectMtsCart(actor.id, listing).isEmpty()
                            || store.handlePacketInsertMtsCart(actor.id, listing) != 1) return false;
                }
                if (!actor.active()) return false;
                tx.commit();
                return true;
            }
        }
    }

    private boolean submit() {
        if (!matches(actor.player) || !actor.player.saveInventory(this) && !completed) return false;
        try {
            transfer.notifyPlayer(actor.player);
            if (offer != null) actor.player.updateSingleStat(Stat.MESO, actor.player.getMeso());
            return true;
        } catch (RuntimeException failure) {
            actor.player.requireInventoryReload();
            throw failure;
        }
    }

    @Override
    public long nextBalance() {
        return offer == null ? balance : balance - FEE;
    }

    @Override
    public boolean matches(Character player) {
        if (completed || actor.player != player || !actor.active() || balance < 0 || nextBalance() < 0
                || player.getMeso() != balance || !transfer.valid() || !unexpired(item)) return false;
        if (offer != null) return offer.current();
        if (ItemInformationProvider.getInstance().isPickupRestricted(item.getItemId())
                && player.haveItemWithId(item.getItemId(), true)) return false;
        for (var part : destinations) {
            Item old = part.previous();
            if (old != null && (old.getPosition() != part.slot() || old.getItemId() != item.getItemId()
                    || old.getSN() != item.getSN() || old.getFlag() != item.getFlag() || old.getPetId() != -1
                    || old.getExpiration() != item.getExpiration() || !Objects.equals(old.getOwner(), item.getOwner())
                    || !Objects.equals(old.getGiftFrom(), item.getGiftFrom()))) return false;
        }
        return true;
    }

    @Override
    public void beforeSave(Connection con) throws SQLException {
        if (checked || !actor.lock(con) || !matches(actor.player)) throw new SQLException();
        var store = MTSDataService.using(con);
        if (offer != null) {
            // 购买和撤单也先锁卖家角色行。只统计仍在售的挂单。
            if (StoreRow.required(store.handlePacketSelectMtsItems(actor.id)).getInt(1) >= MAX_LISTINGS) {
                throw new SQLException();
            }
        } else if (!incoming.equals(store.transfer(actor.id, listing, true))) {
            throw new SQLException();
        }
        checked = true;
    }

    @Override
    public boolean project(List<Pair<Item, InventoryType>> saved) {
        return checked && matches(actor.player) && transfer.projectExchange(saved);
    }

    @Override
    public void write(Connection con, Character player) throws SQLException {
        if (!checked || written || con.getAutoCommit() || !matches(player)) throw new SQLException();
        var store = MTSDataService.using(con);
        if (offer != null) {
            listing = store.insertListing(new Listing(item.getInventoryType().getType(), item.getItemId(),
                    item.getQuantity(), item.getExpiration(), item.getGiftFrom(), actor.id, price, item.getOwner(),
                    player.getName(), LocalDate.now().plusDays(7).toString(), item.getFlag()));
        } else {
            if (store.handlePacketDeleteMtsItems(listing, actor.id) != 1) throw new SQLException();
            store.handlePacketDeleteMtsCart(listing);
        }
        if (!matches(player)) throw new SQLException();
        written = true;
    }

    @Override
    public boolean complete(Character player) {
        if (!written || !matches(player) || !transfer.apply(() -> matches(player))) return false;
        completed = true;
        return true;
    }
}
