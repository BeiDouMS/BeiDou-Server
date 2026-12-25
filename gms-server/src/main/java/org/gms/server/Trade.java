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
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.manipulator.DropCapacity;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.client.inventory.manipulator.KarmaManipulator;
import org.gms.config.GameConfig;
import org.gms.constants.game.GameConstants;
import org.gms.net.server.coordinator.world.InviteCoordinator;
import org.gms.net.server.coordinator.world.InviteCoordinator.InviteResult;
import org.gms.net.server.coordinator.world.InviteCoordinator.InviteResultType;
import org.gms.net.server.coordinator.world.InviteCoordinator.InviteType;
import org.gms.util.I18nUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.util.PacketCreator;
import org.gms.util.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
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

    private Trade partner = null;
    private final List<Item> items = new ArrayList<>();
    private List<Item> exchangeItems;
    private volatile long meso = 0;
    private long exchangeMeso;
    private final AtomicBoolean locked = new AtomicBoolean(false);
    private final Character chr;
    private final byte number;
    private volatile boolean fullTrade = false;

    public Trade(byte number, Character chr) {
        this.chr = chr;
        this.number = number;
    }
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

    private boolean canOffer() {
        Trade other = partner;
        return fullTrade && !locked.get() && other != null && other.fullTrade && other.partner == this
                && chr.getTrade() == this && other.chr.getTrade() == other;
    }

    private boolean lockTrade() {
        synchronized (items) {
            if (!canOffer()) return false;
            locked.set(true);
        }
        partner.getChr().sendPacket(PacketCreator.getTradeConfirmation());
        return true;
    }

    private void fetchExchangedItems() {
        exchangeItems = partner.getItems();
        exchangeMeso = partner.getMeso();
    }

    private void completeTrade(InventoryTransfer delivery) {
        items.clear();
        meso = 0;

        delivery.notifyPlayer(chr);

        if (exchangeMeso > 0) {//此处对金币交易进行扣税处理
            long fee = getFee(exchangeMeso);

            chr.updateSingleStat(Stat.MESO, chr.getMeso());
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
        // 禁止继续报价后再做返还；不能持有报价锁去等待背包锁。
        synchronized (items) {
            fullTrade = false;
        }
        boolean show = GameConfig.getServerBoolean("use_debug");

        // 只有双方都 locked 时才说明 completeTrade 已完成握手、物品即将/已被转移，此时不能退还
        // 但如果 completeTrade 检查失败，会先 unlock 再 cancelTrade，正常客户端不会走 else 分支
        boolean bothLocked = isLocked() && partner != null && partner.isLocked();
        if (!bothLocked) {
            if (!items.isEmpty()) {
                // 原路返还不能消耗 Karma，且要保留赠言、SN 和有效期。
                InventoryTransfer refund = planDelivery(chr.getClient(), items, false);
                if (refund != null && refund.apply(() -> true)) {
                    refund.notifyPlayer(chr);
                } else {
                    // 原路径可能已部分合堆，失败后绝不能再次按初始数量重试。
                    for (Item item : items) {
                        if (!InventoryManipulator.addFromDrop(chr.getClient(), item, show)) {
                            log.error("Trade refund incomplete: character={}, item={}, remaining={}",
                                    chr.getId(), item.getItemId(), item.getQuantity());
                        }
                    }
                }
            }
            if (meso > 0) {
                chr.gainMeso(meso, show, true, show);
            }
        } else {
            Trade p = partner;
            log.error(I18nUtil.getLogMessage("Trade.warn.cancel.bothLocked"),
                chr.getId(), chr.getName(), items.size(), meso,
                p != null ? p.getChr().getId() : 0,
                p != null ? p.getChr().getName() : "null",
                p != null ? p.items.size() : 0,
                p != null ? p.meso : 0);
        }
        meso = 0;
        if (items != null) {
            items.clear();
        }
        exchangeMeso = 0;
        if (exchangeItems != null) {
            exchangeItems.clear();
        }

        chr.sendPacket(PacketCreator.getTradeResult(number, result));
    }

    private boolean isLocked() {
        return locked.get();
    }

    private long getMeso() {
        return meso;
    }

    public void setMeso(long amount) {
        // 报价为追加金额。钱包余额和报价上限必须先验证，失败时两边都不能变。
        boolean accepted;
        synchronized (chr) {
            synchronized (items) {
                if (!canOffer() || amount <= 0 || !fitsAmount(meso, amount, Long.MAX_VALUE)) {
                    chr.sendPacket(PacketCreator.enableActions());
                    return;
                }
                accepted = chr.settleShop(-amount, () -> {
                    meso += amount;
                    return true;
                });
                if (accepted) {
                    chr.sendPacket(PacketCreator.getTradeMesoSet((byte) 0, meso));
                    partner.chr.sendPacket(PacketCreator.getTradeMesoSet((byte) 1, meso));
                }
            }
        }
        if (!accepted) {
            if (chr.getMeso() < amount) {
                chr.dropMessage(5, I18nUtil.getMessage("Character.increaseGuildCapacity.message1"));
            }
            chr.sendPacket(PacketCreator.enableActions());
        }
    }

    public boolean addItem(Item item) {
        synchronized (items) {
            if (!canOffer() || item == null || item.getQuantity() <= 0 || item.getPosition() < 1
                    || item.getPosition() > 9 || items.size() >= 9) {
                return false;
            }
            for (Item it : items) {
                if (it.getPosition() == item.getPosition()) {
                    return false;
                }
            }

            items.add(item);
        }

        return true;
    }

    public void chat(String message) {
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
            return new LinkedList<>(items);
        }
    }

    public long getExchangeMesos() {
        return exchangeMeso;
    }

    static boolean fitsAmount(long current, long addition, long limit) {
        return current >= 0 && addition >= 0 && current <= limit && addition <= limit - current;
    }

    private boolean fitsMeso() {
        long net = exchangeMeso - getFee(exchangeMeso);
        return fitsAmount(chr.getMeso(), net, Long.MAX_VALUE) && chr.canHoldMeso(net);
    }

    private boolean exceedsDailyLimit(int level, int maximum) {
        return level != -1 && maximum != -1 && chr.getLevel() <= level
                && !fitsAmount(chr.getMesosTraded(), exchangeMeso, maximum);
    }

    // 同 ID、同 owner 不代表可以叠放。按实际交付的 flag、有效期和赠言试放；
    // 返还仍需原始 Karma 标记，因此只转换副本。
    static InventoryTransfer planDelivery(Client client, List<Item> offered) {
        return planDelivery(client, offered, true);
    }

    static InventoryTransfer planDelivery(Client client, List<Item> offered, boolean exchange) {
        List<Item> incoming = new ArrayList<>(offered.size());
        for (Item original : offered) {
            Item copy = InventoryTransfer.copy(original);
            if (copy == null) return null;
            if (exchange) KarmaManipulator.toggleKarmaFlagToUntradeable(copy);
            incoming.add(copy);
        }
        var plan = DropCapacity.plan(client, incoming);
        return plan == null ? null : InventoryTransfer.receive(plan);
    }

    // 两侧快照均须通过锁内复核。内层失败时外层也不落格，不会部分到账。
    static boolean deliverBoth(InventoryTransfer first, InventoryTransfer second) {
        return first.apply(() -> second.apply(() -> true));
    }

    // 预检后可能又收到金币。按角色 ID 固定顺序拿存档锁，钱包和目标背包
    // 均用 tryLock 在最终校验内结算；任一余额溢出或落格失败时两侧都不交付。
    private static boolean settleBoth(Trade first, InventoryTransfer firstItems,
                                      Trade second, InventoryTransfer secondItems) {
        if (first.chr.getId() > second.chr.getId()) {
            return settleBoth(second, secondItems, first, firstItems);
        }
        long firstNet = first.exchangeMeso - getFee(first.exchangeMeso);
        long secondNet = second.exchangeMeso - getFee(second.exchangeMeso);
        synchronized (first.chr) {
            synchronized (second.chr) {
                if (first.chr.getTrade() != first || second.chr.getTrade() != second) return false;
                return first.chr.settleTrade(firstNet, () ->
                        second.chr.settleTrade(secondNet, () -> deliverBoth(firstItems, secondItems)));
            }
        }
    }

    private boolean fitsUniquesInInventory() {
        List<Integer> exchangeItemids = new LinkedList<>();
        for (Item item : exchangeItems) {
            exchangeItemids.add(item.getItemId());
        }

        return chr.canHoldUniques(exchangeItemids);
    }

    private synchronized boolean checkTradeCompleteHandshake(boolean updateSelf) {
        Trade self, other;

        if (updateSelf) {
            self = this;
            other = this.getPartner();
        } else {
            self = this.getPartner();
            other = this;
        }

        return self != null && other != null && self.lockTrade() && other.isLocked();
    }

    private boolean checkCompleteHandshake() {  // handshake checkout thanks to Ronan   //感谢Ronan的握手结账
        if (this.getChr().getId() < this.getPartner().getChr().getId()) {
            return this.checkTradeCompleteHandshake(true);
        } else {
            return this.getPartner().checkTradeCompleteHandshake(false);
        }
    }
    /**
     * checkCompleteHandshake 成功后双方 locked=true，如果后续检查失败必须先用此方法解锁再取消，
     * 否则 cancel() 看到 bothLocked=true 会跳过退还导致物品永久丢失。
     */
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

    //完成交易处理
    public static void completeTrade(Character chr) {
        Trade local = chr.getTrade();
        if (local == null || !local.canOffer()) return;
        Trade partner = local.getPartner();
        if (local.checkCompleteHandshake()) {
            // 2026-11-30：终检——握手后仍可能跨图/跑远。此时物品尚未转移，
            // unlockAndCancel 可完整回滚（比 SET_ITEMS 阶段取消更安全）。
            if (local.getChr().getMapId() != partner.getChr().getMapId()
                    || local.getChr().getPosition().distanceSq(partner.getChr().getPosition()) > 400000) {
                unlockAndCancel(local, TradeResult.UNSUCCESSFUL_ANOTHER_MAP);
                chr.message("交易双方不在同一位置，交易已取消。");
                partner.getChr().message("交易双方不在同一位置，交易已取消。");
                return;
            }
            local.fetchExchangedItems();
            partner.fetchExchangedItems();

            if (!local.fitsMeso()) {
                unlockAndCancel(local, TradeResult.UNSUCCESSFUL);
                chr.message(I18nUtil.getMessage("Trade.message.Mesos.Player"));
                partner.getChr().message(I18nUtil.getMessage("Trade.message.Mesos.Partner"));
                return;
            } else if (!partner.fitsMeso()) {
                unlockAndCancel(partner, TradeResult.UNSUCCESSFUL);
                chr.message(I18nUtil.getMessage("Trade.message.Mesos.Player"));
                partner.getChr().message(I18nUtil.getMessage("Trade.message.Mesos.Partner"));
                return;
            }

            InventoryTransfer localDelivery = planDelivery(local.chr.getClient(), local.exchangeItems);
            if (localDelivery == null) {
                if (local.fitsUniquesInInventory()) {   //判断当前角色交易物品是否为唯一物品
                    //非唯一物品
                    unlockAndCancel(local, TradeResult.UNSUCCESSFUL);
                    chr.message(I18nUtil.getMessage("Trade.message.fitsInInventory.Player"));
                    partner.getChr().message(I18nUtil.getMessage("Trade.message.fitsInInventory.Partner"));
                } else {
                    //唯一物品
                    unlockAndCancel(local, TradeResult.UNSUCCESSFUL_UNIQUE_ITEM_LIMIT);
                    partner.getChr().message(I18nUtil.getMessage("Trade.message.fitsUniquesInInventory"));
                }
                return;
            }
            InventoryTransfer partnerDelivery = planDelivery(partner.chr.getClient(), partner.exchangeItems);
            if (partnerDelivery == null) {
                if (partner.fitsUniquesInInventory()) { //判断交易角色交易物品是否为唯一物品
                    //非唯一物品
                    unlockAndCancel(partner, TradeResult.UNSUCCESSFUL);
                    chr.message(I18nUtil.getMessage("Trade.message.fitsInInventory.Player"));
                    partner.getChr().message(I18nUtil.getMessage("Trade.message.fitsInInventory.Partner"));
                } else {
                    //唯一物品
                    unlockAndCancel(partner, TradeResult.UNSUCCESSFUL_UNIQUE_ITEM_LIMIT);
                    chr.message(I18nUtil.getMessage("Trade.message.fitsUniquesInInventory"));
                }
                return;
            }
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
            if (!settleBoth(local, localDelivery, partner, partnerDelivery)) {
                unlockAndCancel(local, TradeResult.UNSUCCESSFUL);
                return;
            }
            if (level != -1 && mesomax != -1) {
                if (local.chr.getLevel() <= level) local.chr.addMesosTraded(local.exchangeMeso);
                if (partner.chr.getLevel() <= level) partner.chr.addMesosTraded(partner.exchangeMeso);
            }

            logTrade(local, partner);
            // 2026-11-30：交易流水入库（双向各一条），与文本日志并列供查询审计。
            // 写库失败只记日志，不影响已完成的交易结算。
            writeTradeLog(local, partner);
            writeTradeLog(partner, local);
            local.completeTrade(localDelivery);
            partner.completeTrade(partnerDelivery);

            partner.getChr().setTrade(null);
            chr.setTrade(null);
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
        if (partner == null || this.getChr().getId() < partner.getChr().getId()) {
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
        if (chr.getTrade() == null) {
            chr.setTrade(new Trade((byte) 0, chr));
        }
    }

    private static boolean hasTradeInviteBack(Character c1, Character c2) {
        Trade other = c2.getTrade();
        if (other != null) {
            Trade otherPartner = other.getPartner();
            if (otherPartner != null) {
                return otherPartner.getChr().getId() == c1.getId();
            }
        }

        return false;
    }

    public static void inviteTrade(Character c1, Character c2) {

        if ((c1.isGM() && !c2.isGM()) && c1.gmLevel() < GameConfig.getServerInt("minimum_gm_level_to_trade")) {//GM等级低于几级不允许与非GM角色进行交易
            c1.message(I18nUtil.getMessage("Trade.inviteTrade.GM.msg1"));
            log.info(I18nUtil.getLogMessage("Trade.info.inviteTrade.GM.msg1"), c1.getName(), c2.getName());
            cancelTrade(c1, TradeResult.NO_RESPONSE);
            return;
        }

        if ((!c1.isGM() && c2.isGM()) && c2.gmLevel() < GameConfig.getServerInt("minimum_gm_level_to_trade")) {
            c1.message(I18nUtil.getMessage("Trade.inviteTrade.GM.msg2"));
            log.info(I18nUtil.getLogMessage("Trade.info.inviteTrade.GM.msg1"), c1.getName(), c2.getName());
            cancelTrade(c1, TradeResult.NO_RESPONSE);
            return;
        }

        if (InviteCoordinator.hasInvite(InviteType.TRADE, c1.getId())) {
            if (hasTradeInviteBack(c1, c2)) {
                c1.message(I18nUtil.getMessage("Trade.inviteTrade.hasTradeInviteBack.msg1"));
            } else {
                c1.message(I18nUtil.getMessage("Trade.inviteTrade.hasTradeInviteBack.msg2"));
            }

            return;
        } else if (c1.getTrade().isFullTrade()) {
            c1.message(I18nUtil.getMessage("Trade.inviteTrade.hasTradeInviteBack.msg3"));
            return;
        }

        if (InviteCoordinator.createInvite(InviteType.TRADE, c1, c1.getId(), c2.getId())) {
            if (c2.getTrade() == null) {
                c2.setTrade(new Trade((byte) 1, c2));
                c2.getTrade().setPartner(c1.getTrade());
                c1.getTrade().setPartner(c2.getTrade());

                c1.sendPacket(PacketCreator.getTradeStart(c1.getClient(), c1.getTrade(), (byte) 0));
                c2.sendPacket(PacketCreator.tradeInvite(c1));
            } else {
                c1.message(I18nUtil.getMessage("Trade.inviteTrade.createInvite.msg1"));
                cancelTrade(c1, TradeResult.NO_RESPONSE);
                InviteCoordinator.answerInvite(InviteType.TRADE, c2.getId(), c1.getId(), false);
            }
        } else {
            c1.message(I18nUtil.getMessage("Trade.inviteTrade.createInvite.msg2"));
            cancelTrade(c1, TradeResult.NO_RESPONSE);
        }
    }

    public static void visitTrade(Character c1, Character c2) {
        InviteResult inviteRes = InviteCoordinator.answerInvite(InviteType.TRADE, c1.getId(), c2.getId(), true);

        InviteResultType res = inviteRes.result;
        if (res == InviteResultType.ACCEPTED) {
            Trade guest = c1.getTrade();
            Trade host = c2.getTrade();
            if (guest != null && host != null) {
                // 与确认和取消共用小角色 ID 一侧的锁。双方均可报价后才通知客户端，
                // 否则收到入场包后立即确认会被 canOffer 拒绝，客户端却已锁定。
                synchronized (c1.getId() < c2.getId() ? guest : host) {
                    if (guest == c1.getTrade() && host == c2.getTrade()
                            && guest.partner == host && host.partner == guest) {
                        var start = PacketCreator.getTradeStart(c1.getClient(), guest, (byte) 1);
                        var joined = PacketCreator.getTradePartnerAdd(c1);
                        guest.fullTrade = true;
                        host.fullTrade = true;
                        c1.sendPacket(start);
                        c2.sendPacket(joined);
                        return;
                    }
                }
            }
            c1.message(I18nUtil.getMessage("Trade.inviteTrade.visitTrade.msg1"));
        } else {
            c1.message(I18nUtil.getMessage("Trade.inviteTrade.visitTrade.msg2"));
            cancelTrade(c1, TradeResult.NO_RESPONSE);
        }
    }

    public static void declineTrade(Character chr) {
        Trade trade = chr.getTrade();
        if (trade == null) return;
        Trade other = trade.partner;
        synchronized (other != null && other.chr.getId() < chr.getId() ? other : trade) {
            // 迟到的拒绝不能撤销已加入的交易，也不能按旧邀请关闭新房间。
            if (chr.getTrade() != trade || trade.fullTrade || trade.partner != other) return;
            if (other != null) {
                if (other.chr.getTrade() != other || other.partner != trade || other.fullTrade) return;
                if (InviteCoordinator.answerInvite(InviteType.TRADE, chr.getId(), other.chr.getId(), false).result == InviteResultType.DENIED) {
                    other.chr.message(I18nUtil.getMessage("Trade.inviteTrade.declineTrade.msg1", chr.getName()));
                }
            }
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

    // 2026-11-30：交易成功写一条流水到 trade_log 表（见迁移 V1.10.0）。
    // 失败只记 error，不阻断已完成的交易结算；同步写库，DB 抖动时会略增结算耗时。
    private static void writeTradeLog(Trade from, Trade to) {
        final String sql = "INSERT INTO trade_log (charid_from, charid_to, meso, fee, items, mapid) VALUES (?, ?, ?, ?, ?, ?)";
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, from.getChr().getId());
            ps.setInt(2, to.getChr().getId());
            final long exchangeMeso = from.getMeso();
            ps.setLong(3, exchangeMeso);
            ps.setLong(4, getFee(exchangeMeso));
            ps.setString(5, getFormattedItemLogMessage(from.getItems()));
            ps.setInt(6, from.getChr().getMapId());
            ps.executeUpdate();
        } catch (SQLException | RuntimeException e) {
            log.error("交易流水入库失败：", e);
        }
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