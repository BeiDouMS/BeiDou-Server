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
package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Stat;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.TradeOffer;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.manipulator.DropCapacity;
import org.gms.client.inventory.manipulator.KarmaManipulator;
import org.gms.config.GameConfig;
import org.gms.constants.game.GameConstants;
import org.gms.server.TradePersistence.Outcome;
import org.gms.dao.mapper.PlayerTradeMapper;
import org.gms.net.packet.InPacket;
import org.gms.net.server.coordinator.world.InviteCoordinator;
import org.gms.net.server.coordinator.world.InviteCoordinator.InviteResult;
import org.gms.net.server.coordinator.world.InviteCoordinator.InviteResultType;
import org.gms.net.server.coordinator.world.InviteCoordinator.InviteType;
import org.gms.util.I18nUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.util.PacketCreator;
import org.gms.util.Pair;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.StringJoiner;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * @author Matze
 * @author Ronan - concurrency safety + check available slots + trade results
                    并发安全+检查可用插槽+交易结果
 */
public class Trade {
    private static final Logger log = LoggerFactory.getLogger(Trade.class);

    public enum TradeResult {
        NO_RESPONSE(1),
        PARTNER_CANCEL(2),
        SUCCESSFUL(7),
        UNSUCCESSFUL(8),
        UNSUCCESSFUL_UNIQUE_ITEM_LIMIT(9),
        UNSUCCESSFUL_ANOTHER_MAP(12),
        UNSUCCESSFUL_DAMAGED_FILES(13);

        private final int res;

        TradeResult(int res) {
            this.res = res;
        }

        private byte getValue() {
            return (byte) res;
        }
    }

    private volatile Trade partner = null;
    private final List<TradeOffer> items = new ArrayList<>();
    private InventoryTransfer delivery;
    private boolean inventoryRejected;
    private List<Item> exchangeItems;
    private volatile long meso = 0;
    private long exchangeMeso;
    private final AtomicBoolean locked = new AtomicBoolean(false);
    private final Character chr;
    private final byte number;
    private volatile boolean fullTrade = false;

    private final CashTradeRoom cash;

    public Trade(byte number, Character chr) {
        this(number, chr, null);
    }

    Trade(byte number, Character chr, CashTradeRoom cash) {
        this.chr = chr;
        this.number = number;
        this.cash = cash;
    }

    public boolean isCash() { return cash != null; }

    boolean cashInvitation(int id) {
        return cash != null && cash.inviteId == id && partner != null && pending(partner, this);
    }

    public void rejectCash(int id) {
        synchronized (roomLock()) {
            if (cashInvitation(id)) declineTrade(chr, this);
        }
    }

    public boolean acceptsCashItem(Item original, int amount) {
        return isCash() && canOffer() && inTradingRange()
                && CashTradeRules.allowed(original, amount, partner.chr.getGender());
    }

    private int slots() { return isCash() ? CashTradeRules.SLOTS : TradeOffer.SLOT_COUNT; }

    /** 按千分率向下取整；先除再乘，最大有符号 long 也不会在计算比例时溢出。 */
    public static long getFee(long meso) {
        if (meso < 100_000L) return 0;
        int rate = meso >= 100_000_000L ? 60
                : meso >= 25_000_000L ? 50
                : meso >= 10_000_000L ? 40
                : meso >= 5_000_000L ? 30
                : meso >= 1_000_000L ? 18 : 8;
        return meso / 1000 * rate + meso % 1000 * rate / 1000;
    }

    /** 报价、回执和确认均由角色 ID 较小一侧的 Trade 串行化，与取消使用同一把锁。 */
    private Trade roomLock() {
        Trade other = partner;
        return other != null && other.chr.getId() < chr.getId() ? other : this;
    }

    private boolean canOffer() {
        return canConfirm() && !partner.isLocked();
    }

    private boolean canConfirm() {
        return !locked.get() && joined();
    }

    private boolean joined() {
        Trade other = partner;
        return fullTrade && other != null && other.cash == cash && other.fullTrade && other.partner == this
                && chr.getTrade() == this && other.chr.getTrade() == other;
    }

    private boolean lockTrade() {
        synchronized (items) {
            if (!canConfirm()) return false;
            locked.set(true);
        }
        partner.getChr().sendPacket(PacketCreator.getTradeConfirmation());
        return true;
    }

    private void fetchExchangedItems() {
        exchangeItems = prepareIncoming(partner.getItems());
        if (isCash() && exchangeItems != null) exchangeItems.forEach(CashTradeRules::bind);
        exchangeMeso = partner.getMeso();
    }

    private void completeTrade() {
        items.clear();
        boolean walletChanged = meso != 0 || exchangeMeso != 0;
        meso = 0;

        delivery.notifyPlayer(chr);
        delivery = null;
        if (walletChanged) chr.updateSingleStat(Stat.MESO, chr.getMeso());

        if (exchangeMeso > 0) {//此处对金币交易进行扣税处理
            long fee = getFee(exchangeMeso);

            if (fee > 0) {
                chr.dropMessage(1, I18nUtil.getMessage("Trade.message.fee", GameConstants.numberWithCommas(fee), GameConstants.numberWithCommas(exchangeMeso - fee)));
            } else {
                chr.dropMessage(1, I18nUtil.getMessage("Trade.message.nofee",GameConstants.numberWithCommas(exchangeMeso)));
            }
        }

        exchangeMeso = 0;
        if (exchangeItems != null) {
            exchangeItems.clear();
        }

        chr.sendPacket(PacketCreator.getTradeResult(number, TradeResult.SUCCESSFUL.getValue()));
    }

    private void cancel(byte result) {
        // 报价从不搬走原物或金币，仅丢弃报价。即使背包、钱包已满也无需补发。
        synchronized (items) {
            fullTrade = false;
            items.clear();
            meso = 0;
        }
        exchangeMeso = 0;
        exchangeItems = null;
        delivery = null;
        chr.sendPacket(PacketCreator.getTradeResult(number, result));
    }

    private boolean isLocked() {
        return locked.get();
    }

    private long getMeso() {
        return meso;
    }

    public void setMeso(long amount) {
        // 报价只记录承诺，钱包直到双方确认才实际变化。取消无需再次加钱。
        synchronized (roomLock()) {
            if (!canOffer() || amount <= 0) {
                chr.sendPacket(PacketCreator.enableActions());
                return;
            }
            if (!fitsAmount(meso, amount, chr.getMeso())) {
                chr.dropMessage(5, I18nUtil.getMessage("Character.increaseGuildCapacity.message1"));
                chr.sendPacket(PacketCreator.enableActions());
                return;
            }
            meso += amount;
            chr.sendPacket(PacketCreator.getTradeMesoSet((byte) 0, meso));
            partner.chr.sendPacket(PacketCreator.getTradeMesoSet((byte) 1, meso));
        }
    }

    public boolean canAddItem(Inventory inventory, short source, byte target) {
        synchronized (items) {
            if (!canOffer() || target < 1 || target > slots() || items.size() >= slots()
                    || inventory == null || chr.getInventory(inventory.getType()) != inventory) return false;
            for (TradeOffer offer : items) {
                if (offer.item().getPosition() == target
                        || (offer.inventory() == inventory && offer.slot() == source)) return false;
            }
            return true;
        }
    }

    public boolean addItem(TradeOffer offer) {
        if (offer == null) return false;
        synchronized (roomLock()) {
            if (!canAddItem(offer.inventory(), offer.slot(), (byte) offer.item().getPosition())) return false;
            if (isCash() && (!inTradingRange() || !CashTradeRules.current(offer, partner.chr.getGender()))) return false;
            var localItem = PacketCreator.getTradeItemAdd((byte) 0, offer.item());
            var peerItem = PacketCreator.getTradeItemAdd((byte) 1, offer.item());
            synchronized (items) {
                items.add(offer);
            }
            // 首次确认不能插在写入与双方报价通知之间。
            chr.sendPacket(localItem);
            partner.chr.sendPacket(peerItem);
            return true;
        }
    }

    public void chat(String message) {
        if (isCash() && (!joined() || !inTradingRange())) return;
        chr.sendPacket(PacketCreator.getTradeChat(chr, message, true));
        if (partner != null) {
            partner.getChr().sendPacket(PacketCreator.getTradeChat(chr, message, false));
        }
    }

    public Trade getPartner() {
        return partner;
    }

    public void setPartner(Trade partner) {
        if (locked.get()) {
            return;
        }
        this.partner = partner;
    }

    public Character getChr() {
        return chr;
    }

    public List<Item> getItems() {
        synchronized (items) {
            List<Item> quoted = new ArrayList<>(items.size());
            for (TradeOffer offer : items) quoted.add(offer.item());
            return quoted;
        }
    }

    public long getExchangeMesos() {
        return exchangeMeso;
    }

    static boolean fitsAmount(long current, long addition, long limit) {
        return current >= 0 && addition >= 0 && current <= limit && addition <= limit - current;
    }

    private boolean checkWallet() {
        long balance = chr.getMeso();
        if (balance < meso) {
            // 报价后余额可能减少，不能把本金不足误报为携带超限。
            unlockAndCancel(this, TradeResult.UNSUCCESSFUL);
            return false;
        }
        long net = exchangeMeso - getFee(exchangeMeso);
        if (fitsAmount(balance - meso, net, Long.MAX_VALUE) && chr.canHoldMeso(Math.max(0, net - meso))) {
            return true;
        }
        unlockAndCancel(this, TradeResult.UNSUCCESSFUL);
        chr.message(I18nUtil.getMessage("Trade.message.Mesos.Player"));
        partner.chr.message(I18nUtil.getMessage("Trade.message.Mesos.Partner"));
        return false;
    }

    private boolean exceedsDailyLimit(int level, int maximum) {
        return level != -1 && maximum != -1 && chr.getLevel() <= level
                && !fitsAmount(chr.getMesosTraded(), exchangeMeso, maximum);
    }

    // 同 ID、同 owner 不代表可以叠放。按实际交付的 flag、有效期和赠言试放；
    // 返还仍需原始 Karma 标记，因此只转换副本。
    static InventoryTransfer planDelivery(Client client, List<Item> offered) {
        return planDelivery(client, offered, List.of());
    }

    static InventoryTransfer planDelivery(Client client, List<Item> offered, List<TradeOffer> outgoing) {
        return allocateDelivery(client, prepareIncoming(offered), outgoing);
    }

    private static List<Item> prepareIncoming(List<Item> offered) {
        List<Item> incoming = new ArrayList<>(offered.size());
        for (Item original : offered) {
            Item copy = InventoryTransfer.copy(original);
            if (copy == null || !TradeOffer.samePet(original, copy)) return null;
            KarmaManipulator.toggleKarmaFlagToUntradeable(copy);
            incoming.add(copy);
        }
        return incoming;
    }

    private static InventoryTransfer allocateDelivery(Client client, List<Item> incoming, List<TradeOffer> outgoing) {
        if (incoming == null) return null;
        var plan = DropCapacity.exchange(client, incoming, outgoing);
        return plan == null ? null : InventoryTransfer.receive(plan, true);
    }

    // 两侧快照均须通过锁内复核。内层失败时外层也不落格，不会部分到账。
    static boolean deliverBoth(InventoryTransfer first, InventoryTransfer second) {
        return first.apply(() -> second.apply(() -> true));
    }

    private static final List<InventoryType> SAVED_BAGS = List.of(InventoryType.EQUIPPED, InventoryType.EQUIP,
            InventoryType.USE, InventoryType.SETUP, InventoryType.ETC, InventoryType.CASH);

    private boolean prepareDelivery() {
        Client client = chr.getClient();
        if (client == null || client.getPlayer() != chr) return false;
        delivery = allocateDelivery(client, exchangeItems, items);
        inventoryRejected = delivery == null;
        return !inventoryRejected;
    }

    private boolean inTradingRange() {
        Character peer = partner.chr;
        if (isCash()) return number == 0 ? cash.connected(chr, peer) : cash.connected(peer, chr);
        var map = chr.getMap();
        return map != null && map == peer.getMap() && chr.isLoggedInWorld() && peer.isLoggedInWorld()
                && !chr.isChangingMaps() && !peer.isChangingMaps()
                && chr.getPosition().distanceSq(peer.getPosition()) <= 400000;
    }

    private boolean currentOffers() {
        for (TradeOffer offer : items) {
            int petId = offer.item().getPetId();
            if (isCash()) {
                if (!CashTradeRules.current(offer, partner.chr.getGender())) return false;
            } else if (!offer.current() || (petId >= 0 && chr.getPetIndex(petId) >= 0)) return false;
        }
        return true;
    }

    private boolean current(Client session) {
        return chr.ownsTradeSession(session) && joined() && inTradingRange()
                && currentOffers() && delivery.valid();
    }

    private TradePersistence.Snapshot snapshot(long net, PlayerTradeMapper.Entry receipt) {
        var version = chr.getInventory(InventoryType.EQUIP).storeVersion().snapshot();
        List<Pair<Item, InventoryType>> saved = new ArrayList<>();
        for (InventoryType type : SAVED_BAGS) {
            for (Item item : chr.getInventory(type).list()) saved.add(new Pair<>(item, type));
        }
        if (!delivery.projectExchange(saved)) return null;
        return new TradePersistence.Snapshot(chr.getId(), chr.getAccountId(), chr.getMeso() - meso + net,
                saved, version, receipt, chr.pendingTradeStorage());
    }

    // 以角色 ID 固定顺序串行化保存，背包和钱包均 tryLock。全程不持房间锁，不向客户端发包。
    private static Outcome settleBoth(Trade first, Trade second) {
        if (first.chr.getId() > second.chr.getId()) return settleBoth(second, first);
        long firstNet = first.exchangeMeso - getFee(first.exchangeMeso);
        long secondNet = second.exchangeMeso - getFee(second.exchangeMeso);
        var firstEntry = tradeEntry(first, second);
        var secondEntry = tradeEntry(second, first);
        Client a = first.chr.getClient(), b = second.chr.getClient();
        synchronized (first.chr) {
            synchronized (second.chr) {
                if (!first.joined() || !first.inTradingRange()
                        || !first.chr.ownsTradeSession(a) || !second.chr.ownsTradeSession(b)) {
                    return Outcome.FAILED;
                }
                List<Inventory> bags = new ArrayList<>();
                for (InventoryType type : SAVED_BAGS) {
                    bags.add(first.chr.getInventory(type));
                    bags.add(second.chr.getInventory(type));
                }
                // 只有数据库明确未提交时才能正常取消。即使已提交但在线投影中途异常，也须冻结后重载。
                class Exchange {
                    Outcome fallback = Outcome.FAILED;

                    boolean commit() {
                        if (!first.current(a) || !second.current(b)) return false;
                        var left = first.snapshot(firstNet, firstEntry);
                        var right = second.snapshot(secondNet, secondEntry);
                        if (left == null || right == null) return false;
                        fallback = Outcome.UNKNOWN;
                        var result = TradePersistence.write(left, right, () -> first.current(a) && second.current(b));
                        if (result == Outcome.FAILED) fallback = Outcome.FAILED;
                        if (result != Outcome.COMMITTED || !deliverBoth(first.delivery, second.delivery)) return false;
                        first.chr.tradeStorageCommitted(left.pendingStorage());
                        second.chr.tradeStorageCommitted(right.pendingStorage());
                        return true;
                    }
                }
                Exchange exchange = new Exchange();
                try {
                    if (InventoryTransfer.withLocks(bags, () ->
                            first.prepareDelivery() && second.prepareDelivery()
                            && first.chr.settleTrade(first.meso, firstNet, () ->
                               second.chr.settleTrade(second.meso, secondNet, exchange::commit)))) {
                        return Outcome.COMMITTED;
                    }
                } catch (RuntimeException | Error failure) {
                    log.error("Trade settlement {} / {}", first.chr.getId(), second.chr.getId(), failure);
                }
                if (exchange.fallback == Outcome.UNKNOWN) {
                    first.chr.requireInventoryReload();
                    second.chr.requireInventoryReload();
                }
                return exchange.fallback;
            }
        }
    }

    private static void detach(Trade first, Trade second) {
        synchronized (first.roomLock()) {
            if (first.chr.getTrade() == first) first.chr.setTrade(null);
            if (second.chr.getTrade() == second) second.chr.setTrade(null);
        }
    }

    private static void close(Trade side) {
        Client session = side.chr.getClient();
        if (session == null || session.getPlayer() != side.chr) return;
        try {
            session.closeSession();
        } catch (RuntimeException failure) {
            log.error("Cannot close stale trade session {}", side.chr.getId(), failure);
        }
    }

    private boolean fitsUniquesInInventory() {
        List<Integer> exchangeItemids = new LinkedList<>();
        for (Item item : exchangeItems) {
            exchangeItemids.add(item.getItemId());
        }

        return chr.canHoldUniques(exchangeItemids);
    }

    /** 0x11 的相对视角与 SET_ITEMS / SET_MESO 一致，始终本人在前。 */
    public record Confirmation(int ownSlots, int peerSlots, long ownMeso, long peerMeso) {
        public static final int BYTES = 2 * Integer.BYTES + 2 * Long.BYTES;
    }

    // 房内报价只允许追加，不能覆盖已有格；若以后支持替换或撤下，协议必须同时校验版本。
    private int slotMask() {
        int mask = 0;
        for (TradeOffer offer : items) {
            int slot = offer.item().getPosition();
            if (slot < 1 || slot > slots()) return -1;
            int bit = 1 << (slot - 1);
            if ((mask & bit) != 0) return -1;
            mask |= bit;
        }
        return mask;
    }

    private boolean matches(Confirmation seen) {
        int own = slotMask();
        int peer = partner.slotMask();
        if (own < 0 || peer < 0) return false;
        if (isCash() && (seen == null || (own | peer) == 0)) return false;
        if (seen == null) return (own | peer) < (1 << 9); // 旧版只显示前 9 格
        return own == seen.ownSlots() && peer == seen.peerSlots()
                && meso == seen.ownMeso() && partner.meso == seen.peerMeso();
    }

    private boolean checkCompleteHandshake(Confirmation seen, InPacket cashProof) {
        synchronized (roomLock()) {
            if (!joined() || (isLocked() && partner.isLocked())) return false;
            if (isCash()) seen = cashProof == null ? null : CashTradeRules.readConfirmation(cashProof, items);
            if (!matches(seen)) {
                // 与上架、加金和两侧回执串行。报价变动时一并退房，尚未扣款或移物。
                cancelHandshake(TradeResult.UNSUCCESSFUL.getValue());
                return false;
            }
            // 首次确认冻结双方报价，只有尚未确认的一方还能完成握手。
            return lockTrade() && partner.isLocked();
        }
    }

    /** 双方确认后若终检失败，先撤销确认再清空未扣款的报价。 */
    private static void unlockAndCancel(Trade local, TradeResult result) {
        Trade partner = local.partner;
        if (partner == null) return;
        synchronized (local.chr.getId() < partner.chr.getId() ? local : partner) {
            if (local.chr.getTrade() != local || partner.chr.getTrade() != partner
                    || partner.partner != local) return;
            local.fullTrade = false;
            partner.fullTrade = false;
            local.locked.set(false);
            partner.locked.set(false);
            local.cancelHandshake(result.getValue());
        }
    }

    public static void completeTrade(Character chr) {
        completeTrade(chr, null);
    }

    public static void completeTrade(Character chr, Confirmation seen) {
        Trade local = chr.getTrade();
        if (local != null) complete(local, seen, null);
    }

    public void confirmCash(InPacket proof) {
        if (isCash()) complete(this, null, proof);
    }

    private static void complete(Trade local, Confirmation seen, InPacket cashProof) {
        if (local.checkCompleteHandshake(seen, cashProof)) {
            Character chr = local.chr;
            Trade partner = local.getPartner();
            if (!local.inTradingRange()) {
                unlockAndCancel(local, TradeResult.UNSUCCESSFUL_ANOTHER_MAP);
                chr.message("交易双方不在同一位置，交易已取消。");
                partner.getChr().message("交易双方不在同一位置，交易已取消。");
                return;
            }
            local.fetchExchangedItems();
            partner.fetchExchangedItems();
            if (local.exchangeItems == null || partner.exchangeItems == null) {
                unlockAndCancel(local, TradeResult.UNSUCCESSFUL);
                return;
            }

            if (!local.checkWallet() || !partner.checkWallet()) return;

            //默认限制15级以内的角色每天不可以交易超过100万金币
            int level = GameConfig.getServerInt("trade_limit_meso_under_level") ;
            int mesomax = GameConfig.getServerInt("trade_limit_meso_max");
            if(level == 0) level = 15;
            if(mesomax == 0) mesomax = 1000000;
            // 双方都可能受限，先校验两人再累计，失败不占用任何一方的当日额度。
            if (local.exceedsDailyLimit(level, mesomax) || partner.exceedsDailyLimit(level, mesomax)) {
                Trade blocked = local.exceedsDailyLimit(level, mesomax) ? local : partner;
                unlockAndCancel(blocked, TradeResult.UNSUCCESSFUL);
                blocked.chr.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("Trade.message.Mesos.PerDayMax", level, mesomax)));
                blocked.partner.chr.sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("Trade.message.Mesos.PerDayMax1", level, mesomax)));
                return;
            }
            Outcome result;
            try {
                result = settleBoth(local, partner);
            } catch (RuntimeException failure) {
                log.error("Cannot prepare trade", failure);
                unlockAndCancel(local, TradeResult.UNSUCCESSFUL);
                return;
            }
            if (result == Outcome.UNKNOWN) {
                detach(local, partner);
                close(local);
                close(partner);
                return;
            }
            if (result == Outcome.FAILED) {
                if (!local.inTradingRange()) {
                    unlockAndCancel(local, TradeResult.UNSUCCESSFUL_ANOTHER_MAP);
                    return;
                }
                Trade failed = local.inventoryRejected ? local : partner.inventoryRejected ? partner : null;
                if (failed == null) {
                    unlockAndCancel(local, TradeResult.UNSUCCESSFUL);
                } else if (failed.fitsUniquesInInventory()) {
                    unlockAndCancel(failed, TradeResult.UNSUCCESSFUL);
                    failed.chr.message(I18nUtil.getMessage("Trade.message.fitsInInventory.Player"));
                    failed.partner.chr.message(I18nUtil.getMessage("Trade.message.fitsInInventory.Partner"));
                } else {
                    unlockAndCancel(failed, TradeResult.UNSUCCESSFUL_UNIQUE_ITEM_LIMIT);
                    failed.partner.chr.message(I18nUtil.getMessage("Trade.message.fitsUniquesInInventory"));
                }
                return;
            }
            try {
                if (level != -1 && mesomax != -1) {
                    if (local.chr.getLevel() <= level) local.chr.addMesosTraded(local.exchangeMeso);
                    if (partner.chr.getLevel() <= level) partner.chr.addMesosTraded(partner.exchangeMeso);
                }
                logTrade(local, partner);
                local.completeTrade();
                partner.completeTrade();
            } catch (RuntimeException failure) {
                log.error("Trade committed but notification failed", failure);
                close(local);
                close(partner);
            } finally {
                detach(local, partner);
            }
        }
    }

    private static void cancelTradeInternal(Character chr, byte selfResult, byte partnerResult) {
        Trade trade = chr.getTrade();
        if (trade == null) {
            return;
        }

        trade.cancel(selfResult);
        if (trade.getPartner() != null) {
            trade.getPartner().cancel(partnerResult);
            trade.getPartner().getChr().setTrade(null);

            InviteCoordinator.answerInvite(InviteType.TRADE, trade.getChr().getId(), trade.getPartner().getChr().getId(), false);
            InviteCoordinator.answerInvite(InviteType.TRADE, trade.getPartner().getChr().getId(), trade.getChr().getId(), false);
        }
        chr.setTrade(null);
    }

    private static byte[] tradeResultsPair(byte result) {
        byte selfResult, partnerResult;

        if (result == TradeResult.PARTNER_CANCEL.getValue()) {
            partnerResult = result;
            selfResult = TradeResult.NO_RESPONSE.getValue();
        } else if (result == TradeResult.UNSUCCESSFUL_UNIQUE_ITEM_LIMIT.getValue()) {
            partnerResult = TradeResult.UNSUCCESSFUL.getValue();
            selfResult = result;
        } else {
            partnerResult = result;
            selfResult = result;
        }

        return new byte[]{selfResult, partnerResult};
    }

    private synchronized void tradeCancelHandshake(boolean updateSelf, byte result) {
        byte selfResult, partnerResult;
        Trade self;

        byte[] pairedResult = tradeResultsPair(result);
        selfResult = pairedResult[0];
        partnerResult = pairedResult[1];

        if (updateSelf) {
            self = this;
        } else {
            self = this.getPartner();
        }

        // 已进入结算的交易由结算成功或 unlockAndCancel 统一收尾。
        if (self == null || self.chr.getTrade() != self
                || (self.isLocked() && self.partner != null && self.partner.isLocked())) return;
        cancelTradeInternal(self.getChr(), selfResult, partnerResult);
    }

    private void cancelHandshake(byte result) {  // handshake checkout thanks to Ronan
        Trade partner = this.getPartner();
        if (partner == null) {
            synchronized (this) {
                // 建立邀请也持有发起方交易锁。等待期间配对成功时，改用双方共用的锁。
                partner = this.partner;
                if (partner == null) {
                    tradeCancelHandshake(true, result);
                    return;
                }
            }
        }
        if (this.getChr().getId() < partner.getChr().getId()) {
            this.tradeCancelHandshake(true, result);
        } else {
            partner.tradeCancelHandshake(false, result);
        }
    }

    public static void cancelTrade(Character chr, TradeResult result) {
        Trade trade = chr.getTrade();
        if (trade == null) {
            return;
        }

        trade.cancelHandshake(result.getValue());
    }

    public static void startTrade(Character chr) {
        synchronized (chr) {
            if (chr.getTrade() == null) chr.setTrade(new Trade((byte) 0, chr));
        }
    }

    public static void rejectEmptyInvite(Trade host, TradeResult result) {
        synchronized (host) {
            if (host.number != 0 || host.chr.getTrade() != host || host.partner != null || host.fullTrade) return;
            host.cancel(result.getValue());
            host.chr.setTrade(null);
        }
    }

    // 同意、拒绝、取消和超时都在角色 ID 较小的一侧串行，并只认原来的房间对象。
    private static boolean pending(Trade host, Trade guest) {
        return host.number == 0 && guest.number == 1 && host.chr.getTrade() == host
                && guest.chr.getTrade() == guest && host.partner == guest && guest.partner == host
                && !host.fullTrade && !guest.fullTrade;
    }

    private static void expireInvite(Trade host, Trade guest) {
        synchronized (host.chr.getId() < guest.chr.getId() ? host : guest) {
            if (!pending(host, guest)) return;
            // 调度器已移除原邀请。不能再按角色 ID 删除同一对角色后来发出的邀请。
            host.cancel(TradeResult.NO_RESPONSE.getValue());
            guest.cancel(TradeResult.NO_RESPONSE.getValue());
            host.chr.setTrade(null);
            guest.chr.setTrade(null);
        }
    }

    public static void inviteTrade(Character c1, Character c2) {
        Trade host = c1.getTrade();
        if (host == null || host.number != 0 || host.partner != null || host.fullTrade || c1 == c2) return;
        if ((c1.isGM() && !c2.isGM()) && c1.gmLevel() < GameConfig.getServerInt("minimum_gm_level_to_trade")) {//GM等级低于几级不允许与非GM角色进行交易
            c1.message(I18nUtil.getMessage("Trade.inviteTrade.GM.msg1"));
            log.info(I18nUtil.getLogMessage("Trade.info.inviteTrade.GM.msg1"), c1.getName(), c2.getName());
            rejectEmptyInvite(host, TradeResult.NO_RESPONSE);
            return;
        }

        if ((!c1.isGM() && c2.isGM()) && c2.gmLevel() < GameConfig.getServerInt("minimum_gm_level_to_trade")) {
            c1.message(I18nUtil.getMessage("Trade.inviteTrade.GM.msg2"));
            log.info(I18nUtil.getLogMessage("Trade.info.inviteTrade.GM.msg1"), c1.getName(), c2.getName());
            rejectEmptyInvite(host, TradeResult.NO_RESPONSE);
            return;
        }

        Trade guest = new Trade((byte) 1, c2, host.cash);
        synchronized (host) {
            if (c1.getTrade() != host || host.partner != null || host.fullTrade) return;
            synchronized (guest) {
                // guest 尚未公开。与目标角色自己发起 CREATE 互斥，避免覆盖已有或正在关闭的房间。
                synchronized (c2) {
                    if ((host.isCash() && !host.cash.canInvite(c1, c2))
                            || c2.getTrade() != null || c2.getMiniGame() != null || c1.getMap() != c2.getMap()
                            || c1.isChangingMaps() || c2.isChangingMaps() || c1.isAwayFromWorld() || c2.isAwayFromWorld()) {
                        c1.message(I18nUtil.getMessage("Trade.inviteTrade.createInvite.msg1"));
                        rejectEmptyInvite(host, TradeResult.NO_RESPONSE);
                        return;
                    }
                    if (!InviteCoordinator.createTradeInvite(c1, c2.getId(), () -> expireInvite(host, guest))) {
                        c1.message(I18nUtil.getMessage("Trade.inviteTrade.createInvite.msg2"));
                        rejectEmptyInvite(host, TradeResult.NO_RESPONSE);
                        return;
                    }
                    guest.partner = host;
                    host.partner = guest;
                    c2.setTrade(guest);
                }
                // 断线清理可能刚好赶在上面的 setTrade 之前。
                if (c2.isAwayFromWorld() || c2.isChangingMaps() || c1.getMap() != c2.getMap()) {
                    cancelTradeInternal(c1, TradeResult.NO_RESPONSE.getValue(), TradeResult.NO_RESPONSE.getValue());
                    return;
                }
                c1.sendPacket(PacketCreator.getTradeStart(c1.getClient(), host, (byte) 0));
                c2.sendPacket(host.isCash() ? PacketCreator.cashTradeInvite(c1, host.cash.inviteId)
                        : PacketCreator.tradeInvite(c1));
            }
        }
    }

    public static void visitTrade(Character c1, Character c2) {
        visitTrade(c1, c2, 0);
    }

    public void visitCash(Client client, int id) {
        if (client == chr.getClient() && client.getPlayer() == chr && cashInvitation(id)) {
            visitTrade(chr, partner.chr, id);
        }
    }

    private static void visitTrade(Character c1, Character c2, int id) {
        Trade guest = c1.getTrade();
        Trade host = c2.getTrade();
        if (guest == null || host == null) return;
        synchronized (c1.getId() < c2.getId() ? guest : host) {
            if (!pending(host, guest)) return;
            if (guest.isCash()) {
                if (!guest.cashInvitation(id)) return;
                var permit = CashTradeAuth.take(c1.getClient());
                if (permit == null || !permit.valid(c1.getClient(), c2, 4, id)) {
                    guest.rejectCash(id);
                    return;
                }
            } else if (id != 0) return;
            InviteResult invite = InviteCoordinator.answerInvite(InviteType.TRADE, c1.getId(), c2.getId(), true);
            if (invite.result != InviteResultType.ACCEPTED) return;
            // 调度器可能返回 ACCEPTED 但原邀请人已离线，且邀请等待期内双方可移动或换图。
            if (invite.from != c2 || !host.inTradingRange()) {
                cancelTradeInternal(c1, TradeResult.UNSUCCESSFUL_ANOTHER_MAP.getValue(),
                        TradeResult.UNSUCCESSFUL_ANOTHER_MAP.getValue());
                return;
            }
            var start = PacketCreator.getTradeStart(c1.getClient(), guest, (byte) 1);
            var joined = PacketCreator.getTradePartnerAdd(c1);
            guest.fullTrade = true;
            host.fullTrade = true;
            c1.sendPacket(start);
            c2.sendPacket(joined);
        }
    }

    public static void declineTrade(Character chr) {
        Trade guest = chr.getTrade();
        if (guest != null && !guest.isCash()) declineTrade(chr, guest);
    }

    private static void declineTrade(Character chr, Trade guest) {
        if (guest.partner == null) return;
        Trade host = guest.partner;
        synchronized (host.chr.getId() < chr.getId() ? host : guest) {
            if (!pending(host, guest)) return;
            InviteResult invite = InviteCoordinator.answerInvite(InviteType.TRADE, chr.getId(), host.chr.getId(), false);
            if (invite.result != InviteResultType.DENIED) return;
            host.chr.message(I18nUtil.getMessage("Trade.inviteTrade.declineTrade.msg1", chr.getName()));
            cancelTradeInternal(chr, TradeResult.NO_RESPONSE.getValue(), TradeResult.PARTNER_CANCEL.getValue());
        }
    }

    public boolean isFullTrade() {
        return fullTrade;
    }

    public void setFullTrade(boolean fullTrade) {
        this.fullTrade = fullTrade;
    }

    /*
    交易结果后台输出
     */
    private static void logTrade(Trade trade1, Trade trade2) {
        try {
            String name1 = trade1.getChr().getName();
            String name2 = trade2.getChr().getName();
            StringBuilder message = new StringBuilder();
//        message.append(I18nUtil.getLogMessage("Trade.info.inviteTrade.logTrade.msg1" ) + "\n");
            message.append(I18nUtil.getLogMessage("Trade.info.inviteTrade.logTrade.msg1", name1, name2) + "\n");
            //Trade 1 to trade 2
//        message.append(I18nUtil.getLogMessage("Trade.info.inviteTrade.logTrade.msg2" ) + "\n");
            message.append(I18nUtil.getLogMessage("Trade.info.inviteTrade.logTrade.msg2", name1, name2, trade1.getMeso(), getFormattedItemLogMessage(trade1.getItems())) + "\n");

            //Trade 2 to trade 1
//        message.append(I18nUtil.getLogMessage("Trade.info.inviteTrade.logTrade.msg2" ) + "\n");
            message.append(I18nUtil.getLogMessage("Trade.info.inviteTrade.logTrade.msg2", name2, name1, trade2.getMeso(), getFormattedItemLogMessage(trade2.getItems())) + "\n");

            log.info(message.toString());
        } catch (Exception e) {
            log.error("交易结果出现异常：",e);
        }
    }

    private static PlayerTradeMapper.Entry tradeEntry(Trade from, Trade to) {
        long amount = from.getMeso();
        return new PlayerTradeMapper.Entry(from.getChr().getId(), to.getChr().getId(), amount, getFee(amount),
                getFormattedItemLogMessage(from.getItems()), from.getChr().getMapId());
    }

    private static String getFormattedItemLogMessage(List<Item> items) {
        StringJoiner sj = new StringJoiner(", ", "[", "]");
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        for (Item item : items) {
            String itemName = ii.getName(item.getItemId());
//            sj.add(String.format("%dx %s (%d)", item.getQuantity(), itemName, item.getItemId()));
            sj.add(I18nUtil.getLogMessage("Trade.info.inviteTrade.logTrade.msg3" , item.getQuantity(), itemName, item.getItemId()) + "\n");
        }
        return sj.toString();
    }
}
