package org.gms.service;

import lombok.extern.slf4j.Slf4j;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.config.GameConfig;
import org.gms.constants.game.GameConstants;
import org.gms.constants.id.ItemId;
import org.gms.dao.mapper.SlotPurchaseMapper.Card;
import org.gms.dao.mapper.SlotPurchaseMapper.Charge;
import org.gms.dao.mapper.SlotPurchaseMapper.Increase;
import org.gms.dao.mapper.SlotPurchaseMapper.Owner;
import org.gms.server.CashShop;
import org.gms.server.Storage;
import org.gms.service.SlotPurchaseStore.Outcome;
import org.gms.util.DatabaseConnection;
import org.gms.util.I18nUtil;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;

import static org.gms.service.SlotPurchaseStore.*;

/** 角色监视器串行化存档，商城监视器串行化货币。背包锁只在发布时尝试获取，不跨 JDBC。 */
@Slf4j
public final class SlotPurchaseService {
    public static final int SLOT_COUPON = EXTRA_SLOT;
    public static final int ACCOUNT = CHARACTER;
    public static final int WAREHOUSE = STORAGE;
    private static final ThreadLocal<CardUse> CREATING = new ThreadLocal<>();

    private SlotPurchaseService() {}

    public static boolean purchase(Client client, Character player, int currency, int cost, int type, int amount) {
        if (type < CHARACTER || type > STORAGE || amount <= 0) return false;
        int[] amounts = new int[STORAGE + 1];
        amounts[type] = amount;
        return purchase(client, player, currency, cost, amounts);
    }

    public static boolean purchase(Client client, Character player, int currency, int cost, int[] amounts) {
        if (amounts == null || amounts.length < 5 || amounts.length > 6 || cost <= 0) return false;
        synchronized (player) {
            CashShop shop = player.getCashShop();
            if (shop == null || !ready(client, player)) return false;
            synchronized (shop) {
                var owner = owner(client, player);
                Charge charge = new Charge(currency, shop.getCash(currency), cost, shop.mtsWalletVersion());
                if (charge.balance() < cost) return false;
                List<Increase> changes = new ArrayList<>();
                for (int type = 0; type < amounts.length; type++) {
                    int amount = amounts[type];
                    if (amount == 0) continue;
                    int before;
                    int limit;
                    if (type == CHARACTER) {
                        before = owner.characterSlots();
                        limit = GameConstants.MAX_CHARACTER_SLOTS;
                    } else if (type == STORAGE) {
                        Storage storage = player.getStorage();
                        if (storage == null) return false;
                        before = storage.getSlots();
                        limit = 48;
                    } else {
                        before = player.getSlots(type);
                        limit = GameConfig.getServerShort("inventory_slot_limit");
                        if (limit <= 0) limit = 96;
                    }
                    if (amount < 0 || before < 0 || (long) before + amount > limit) return false;
                    changes.add(new Increase(type, before, amount, limit));
                }
                Outcome result = transact(DatabaseConnection::getConnection, con -> {
                    pay(con, owner, charge, changes);
                    if (!ready(client, player) || player.getCashShop() != shop) throw new SQLException();
                });
                if (result != Outcome.APPLIED) {
                    if (result == Outcome.UNKNOWN) freeze(client, player);
                    return false;
                }
                boolean applied = false;
                try {
                    if (!ready(client, player) || player.getCashShop() != shop
                            || shop.getCash(currency) != charge.balance()) return false;
                    if (!publishCapacity(client, player, changes)) return false;
                    shop.gainCash(currency, -cost);
                    client.recordSlotPurchase();
                    applied = true;
                    return true;
                } finally {
                    if (!applied) freeze(client, player);
                }
            }
        }
    }

    private static boolean publishCapacity(Client client, Character player, List<Increase> changes) {
        Increase first = changes.getFirst();
        if (first.type() == CHARACTER) {
            if (client.getCharacterSlots() != first.before()) return false;
            client.setCharacterSlots((byte) (first.before() + 1));
            return true;
        }
        if (first.type() == STORAGE) {
            return player.getStorage().applyPurchasedSlots(first.before(), first.amount());
        }
        List<Inventory> bags = changes.stream()
                .map(change -> player.getInventory(InventoryType.getByType((byte) change.type()))).toList();
        return InventoryTransfer.withLocks(bags, () -> {
            for (int i = 0; i < bags.size(); i++) {
                if (bags.get(i).getSlotLimit() != changes.get(i).before()) return false;
            }
            for (int i = 0; i < bags.size(); i++) {
                Increase change = changes.get(i);
                bags.get(i).setSlotLimit(change.before() + change.amount());
            }
            return true;
        });
    }

    private static boolean ready(Client client, Character player) {
        return client != null && client.getPlayer() == player && player.getClient() == client
                && client.getAccID() == player.getAccountId() && client.getWorld() == player.getWorld()
                && client.isLoggedIn() && client.isSessionActive() && client.slotPurchaseReady()
                && player.readyForSlotPurchase();
    }

    private static Owner owner(Client client, Character player) {
        return new Owner(client.getAccID(), player.getId(), player.getWorld(), client.getCharacterSlots());
    }

    private static void freeze(Client client, Character player) {
        player.requireSlotPurchaseReload();
        try {
            log.error(I18nUtil.getLogMessage("SlotPurchase.failed"), Outcome.UNKNOWN);
            if (client.isSessionActive()) {
                player.dropMessage(1, I18nUtil.getMessage("SlotPurchase.retry"));
            }
        } finally {
            if (client.isSessionActive()) client.closeSession();
        }
    }

    /** 只在建角同步调用栈中借用。名称、职业、外观等验证通过前不改账号容量。 */
    private static final class CardUse {
        final Client client;
        final Character player;
        final Owner owner;
        final Card card;
        final InventoryTransfer payment;
        boolean pendingCommit;
        boolean published;

        CardUse(Client client, Character player, Item source, InventoryTransfer payment) {
            this.client = client;
            this.player = player;
            this.owner = owner(client, player);
            this.card = new Card(source.getPosition(), source.getItemId(), source.getQuantity(), source.getExpiration());
            this.payment = payment;
        }

        void write(Connection con, int createdId) throws SQLException {
            if (pendingCommit || !ready(client, player) || !payment.valid()) throw new SQLException();
            SlotPurchaseStore.useCard(con, owner, card, createdId, GameConfig.getServerBoolean("collective_chr_slot"));
            if (!payment.valid() || !ready(client, player)) throw new SQLException();
        }

        boolean publish() {
            if (!ready(client, player) || client.getCharacterSlots() != owner.characterSlots()
                    || !payment.apply(() -> true)) return false;
            if (card.itemId() != LIFE_A) client.setCharacterSlots((byte) (owner.characterSlots() + 1));
            client.recordSlotPurchase();
            published = true;
            return true;
        }
    }

    /** 返回原建角状态码。仅 5430000 不创建角色，A 型消耗已有角色位，B 型另增一位。 */
    public static int useCharacterCard(Client client, Character player, short position, int itemId, IntSupplier creator) {
        if (itemId != EXTRA_SLOT && itemId != LIFE_A && itemId != ItemId.MAPLE_LIFE_B) return -2;
        synchronized (player) {
            if (!ready(client, player) || !player.isAlive() || CREATING.get() != null) return -2;
            if (itemId != LIFE_A && !client.canGainCharacterSlot()) return -3;
            Inventory inventory = player.getInventory(InventoryType.CASH);
            Item item = inventory.getItem(position);
            if (item == null || item.getItemId() != itemId || item.getPosition() != position || item.getQuantity() < 1
                    || (item.getExpiration() > 0 && item.getExpiration() <= System.currentTimeMillis())) return -2;
            InventoryTransfer payment = InventoryTransfer.remove(inventory, item, (short) 1);
            if (payment == null || !payment.valid()) return -2;
            CardUse use = new CardUse(client, player, item, payment);
            try {
                if (itemId == EXTRA_SLOT) {
                    Outcome result = transact(DatabaseConnection::getConnection, con -> use.write(con, 0));
                    use.pendingCommit = result != Outcome.REJECTED;
                    if (result != Outcome.APPLIED || !use.publish()) return -2;
                } else {
                    CREATING.set(use);
                    int status = creator.getAsInt();
                    if (status != 0) return status;
                    if (!use.published) return -2;
                }
            } finally {
                CREATING.remove();
                if (use.pendingCommit && !use.published) freeze(client, player);
            }
            payment.notifyPlayer(player);
            return 0;
        }
    }

    public static boolean hasProvisionalSlot(Client client) {
        CardUse use = CREATING.get();
        return use != null && use.client == client && use.card.itemId() == ItemId.MAPLE_LIFE_B
                && !use.pendingCommit && client.canGainCharacterSlot();
    }

    public static void writeCharacterCard(Connection con, Character created) throws SQLException {
        CardUse use = CREATING.get();
        if (use == null) return;
        if (created.getClient() != use.client || created.getAccountId() != use.owner.accountId()
                || created.getWorld() != use.owner.world()) throw new SQLException();
        use.write(con, created.getId());
        use.pendingCommit = true;
    }

    public static void completeCharacterCard(Character created) throws SQLException {
        CardUse use = CREATING.get();
        if (use != null && (!use.pendingCommit || created.getClient() != use.client || !use.publish())) {
            throw new SQLException();
        }
    }
}
