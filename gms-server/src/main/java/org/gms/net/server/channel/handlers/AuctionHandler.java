package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.OutPacket;
import org.gms.net.packet.Packet;
import org.gms.service.AuctionService;
import org.gms.service.AuctionService.AuctionItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/** 083 自定义拍卖。上架按单价，整单确认总价，拆单确认单价与数量。 */
public final class AuctionHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(AuctionHandler.class);

    // 模式常量（197 MtsOpcode）
    private static final int MODE_ENTER = 0;
    private static final int MODE_LEAVE = 1;
    private static final int MODE_LIST = 10;
    private static final int MODE_RELIST = 11;
    private static final int MODE_TAKE_DOWN = 12;
    private static final int MODE_BUY = 20;
    private static final int MODE_BUY_COUNT = 21;
    private static final int MODE_CLAIM_REWARD = 30;
    private static final int MODE_CLAIM_ITEM = 31;
    private static final int MODE_SEARCH_HOME = 40;
    private static final int MODE_SEARCH_QUOTES = 41;
    private static final int MODE_SELL_WINDOW = 50;
    private static final int MODE_COMPLETE_WINDOW = 51;

    // 回包错误码（197 MtsOpcode）
    private static final Map<Client, Session> SESSIONS = Collections.synchronizedMap(new WeakHashMap<>());

    static final class Session {
        int character;
        int serial;
        boolean reserve(int current, int request) {
            if (character != current || current <= 0 || request <= serial) return false;
            serial = request;
            return true;
        }
    }

    @Override
    public void handlePacket(InPacket p, Client c) {
        if (p.available() < 4) return;
        int mode = p.readInt();
        Character chr = c.getPlayer();
        if (chr == null || !c.tryacquireClient()) {
            c.sendPacket(message(mode, 102, 0));
            return;
        }
        try {
            Session session = SESSIONS.computeIfAbsent(c, ignored -> new Session());
            if (mode == MODE_LEAVE) {
                session.character = 0;
                return;
            }
            if (c.getPlayer() != chr || !chr.isAlive() || chr.requiresMerchantReload()
                    || chr.getTrade() != null || chr.getPlayerShop() != null || chr.getHiredMerchant() != null) {
                c.sendPacket(message(mode, 102, 0));
                return;
            }
            if (mode == MODE_ENTER && p.available() == 0) {
                session.character = chr.getId();
                c.sendPacket(message(mode, 0, 0));
                c.sendPacket(listPacket(AuctionService.loadQuotes(), MODE_SEARCH_QUOTES));
                c.sendPacket(listPacket(AuctionService.loadSelling(), MODE_SEARCH_HOME));
                return;
            }
            if (session.character != chr.getId()) {
                c.sendPacket(message(mode, 102, 0));
                return;
            }
            if (mode == MODE_SEARCH_HOME || mode == MODE_SEARCH_QUOTES) {
                if (p.available() < 9 || p.available() > 512) return;
                p.readByte();
                p.readInt();
                String first = p.readString(), second = p.readString();
                var items = mode == MODE_SEARCH_HOME ? AuctionService.loadSelling() : AuctionService.loadQuotes();
                c.sendPacket(listPacket(AuctionService.search(items, first, second), mode));
                return;
            }
            int account = chr.getAccountId();
            if (mode == MODE_SELL_WINDOW) {
                c.sendPacket(sellPacket(AuctionService.loadSellingByAccount(account)));
                return;
            }
            if (mode == MODE_COMPLETE_WINDOW) {
                c.sendPacket(completePacket(AuctionService.loadComplete(account), account));
                return;
            }
            int body = switch (mode) {
                case MODE_LIST -> 41;
                case MODE_TAKE_DOWN, MODE_RELIST, MODE_CLAIM_REWARD, MODE_CLAIM_ITEM -> 8;
                case MODE_BUY -> 16;
                case MODE_BUY_COUNT -> 20;
                default -> -1;
            };
            if (body < 0 || p.available() != 4 + body || !session.reserve(chr.getId(), p.readInt())) {
                c.sendPacket(message(mode, 102, 0));
                return;
            }
            long id = mode == MODE_LIST ? 0 : p.readLong();
            int result;
            synchronized (chr) {
                if (c.getPlayer() != chr || !chr.isAlive() || (mode != MODE_LIST && id <= 0)) result = 102;
                else result = switch (mode) {
                    case MODE_LIST -> list(chr, p);
                    case MODE_TAKE_DOWN -> AuctionService.takeDown(id, account) ? 0 : 102;
                    case MODE_RELIST -> AuctionService.relist(id, chr) ? 0 : 102;
                    case MODE_BUY -> AuctionService.buy(id, 0, p.readLong(), true, chr);
                    case MODE_BUY_COUNT -> AuctionService.buy(id, p.readInt(), p.readLong(), false, chr);
                    case MODE_CLAIM_REWARD, MODE_CLAIM_ITEM -> AuctionService.claim(id, mode, chr);
                    default -> 102;
                };
            }
            c.sendPacket(message(mode, result, id));
            if (chr.requiresMerchantReload()) {
                c.disconnect(false, false);
                return;
            }
            c.sendPacket(sellPacket(AuctionService.loadSellingByAccount(account)));
            c.sendPacket(completePacket(AuctionService.loadComplete(account), account));
            c.sendPacket(listPacket(AuctionService.loadSelling(), MODE_SEARCH_HOME));
            if (mode == MODE_BUY || mode == MODE_BUY_COUNT)
                c.sendPacket(listPacket(AuctionService.loadQuotes(), MODE_SEARCH_QUOTES));
        } catch (RuntimeException failure) {
            log.warn("[Auction] request failed mode={} cid={}", mode, chr.getId(), failure);
            c.sendPacket(message(mode, 102, 0));
        } finally {
            c.releaseClient();
        }
    }

    private static int list(Character chr, InPacket p) {
        if (p.readInt() != 0) return 102;
        int expected = p.readInt(), quantity = p.readInt();
        long unit = p.readLong();
        int hours = p.readInt();
        byte type = p.readByte();
        short slot = p.readShort();
        if (p.readShort() != 0 || p.readInt() != 0 || type < 1 || type > 4 || slot < 1) return 102;
        long fee = p.readLong();
        var bag = chr.getInventory(InventoryType.getByType(type));
        Item item = bag.getItem(slot);
        if (item == null || item.getItemId() != expected || item.getPosition() != slot
                || item.getInventoryType() != bag.getType() || slot > bag.getSlotLimit()) return 102;
        if (chr.getMeso() < fee) return 106;
        if (AuctionService.loadSellingByAccount(chr.getAccountId()).size() >= 20) return 103;
        return AuctionService.list(chr, item, quantity, unit, hours, fee) ? 0 : 102;
    }

    private static Packet message(int mode, int code, long id) {
        OutPacket out = OutPacket.create(SendOpcode.AUCTION_MESSAGE);
        out.writeInt(mode);
        out.writeInt(code);
        out.writeLong(id);
        out.writeLong(AuctionService.shelfFee());
        return out;
    }

    private static Packet listPacket(List<AuctionItem> items, int subMode) {
        OutPacket out = OutPacket.create(SendOpcode.AUCTION_LIST);
        out.writeInt(subMode);
        return brief(out, items);
    }

    private static Packet sellPacket(List<AuctionItem> items) {
        return brief(OutPacket.create(SendOpcode.AUCTION_SELL_LIST), items);
    }

    private static Packet brief(OutPacket out, List<AuctionItem> items) {
        int count = Math.min(items.size(), 80);
        out.writeInt(count);
        for (AuctionItem a : items.subList(0, count)) {
            out.writeLong(a.getInventoryItemId());
            out.writeInt(a.getStatus());
            out.writeInt(a.getItemId());
            out.writeInt(a.getQuantity());
            out.writeLong(a.getMeso());
            out.writeLong(a.getExpiredDate());
            out.writeString(a.getOwnerName());
            writeDetail(out, a);
        }
        return out;
    }

    private static Packet completePacket(List<AuctionItem> items, int account) {
        OutPacket out = OutPacket.create(SendOpcode.AUCTION_COMPLETE_LIST);
        out.writeInt(items.size());
        for (AuctionItem a : items) {
            out.writeLong(a.getInventoryItemId());
            out.writeInt(a.getStatus());
            out.writeInt(a.getItemId());
            out.writeInt(a.getQuantity());
            out.writeLong(a.getStatus() == AuctionService.STATUS_TAKEN_DOWN ? a.getMeso() : a.getBid());
            out.writeByte(AuctionService.actionFor(a, account));
            writeDetail(out, a);
        }
        return out;
    }

    // 客户端 AuctionHandlers.cpp 按相同顺序读取。词条按无符号 short 传输。
    static void writeDetail(OutPacket out, AuctionItem a) {
        var s = a.getEquipSnapshot();
        Item restored = s == null ? null : AuctionService.restoreItem(a);
        out.writeShort(a.getFlag());
        out.writeLong(a.getExpiration());
        if (!(restored instanceof Equip e)) {
            out.writeByte(0);
            return;
        }
        out.writeByte(1);
        for (int value : new int[]{s.level, s.upgradeSlots, s.vicious, s.starForce, s.potState, s.addState,
                e.getPotOptionLevel(), e.getAddOptionLevel(), e.getSfBonusStreak(), e.getSfTrace()}) out.writeByte(value);
        for (int value : new int[]{s.str, s.dex, s.inte, s.luk, s.hp, s.mp, s.watk, s.matk, s.wdef, s.mdef,
                s.acc, s.avoid, s.hands, s.speed, s.jump, s.spark, s.soul, s.potential1, s.potential2, s.potential3,
                s.bonusPotential1, s.bonusPotential2, s.bonusPotential3}) out.writeShort(value);
        for (short field : FlameRollHandler.current(e).values()) out.writeShort(field);
        out.writeInt(s.anvilItemId);
        out.writeInt(e.getSoulEnchanter());
        out.writeInt(e.getSoulOption());
        out.writeInt(e.getSoulSkill());
        out.writeLong(s.limitBreak);
        out.writeLong(s.addLimitPoint);
    }
}
