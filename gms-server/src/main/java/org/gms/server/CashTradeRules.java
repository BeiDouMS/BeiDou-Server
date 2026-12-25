package org.gms.server;

import org.gms.client.inventory.Equip;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.TradeOffer;
import org.gms.client.inventory.manipulator.KarmaManipulator;
import org.gms.constants.id.ItemId;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.packet.InPacket;

import java.util.Comparator;
import java.util.List;
import java.util.zip.CRC32;

/** 现金面交的专属准入与确认格式，不修改普通房和店铺的现金道具开关。 */
public final class CashTradeRules {
    private CashTradeRules() {}

    static final int SLOTS = TradeOffer.SLOT_COUNT;
    // 沿用不可再剪的永久绑定组合。原合成系统不接受现金道具，两个来源不会互相命中。
    private static final int BOUND = ItemConstants.UNTRADEABLE | ItemConstants.MERGE_UNTRADEABLE;
    private static final int BLOCKED = BOUND | ItemConstants.LOCK | ItemConstants.SANDBOX
            | ItemConstants.ACCOUNT_SHARING | ItemConstants.PET_COME;

    public static boolean bound(Item item) {
        return (item.getFlag() & BOUND) == BOUND && ItemInformationProvider.getInstance().isCash(item.getItemId());
    }

    static void bind(Item delivery) {
        KarmaManipulator.toggleKarmaFlagToUntradeable(delivery);
        delivery.setFlag((short) (delivery.getFlag() | BOUND));
    }

    static boolean allowed(Item item, int quantity, int recipientGender) {
        if (item == null || quantity <= 0 || quantity != item.getQuantity() || item.getPosition() <= 0
                || (item.getFlag() & BLOCKED) != 0 || item.getPetId() >= 0 || item.getPet() != null
                || (item.getExpiration() != -1 && item.getExpiration() <= System.currentTimeMillis())) return false;
        int id = item.getItemId();
        if (ItemConstants.isPet(id) || ItemConstants.isCashStore(id) || id / 10000 == 111
                || ItemId.isWeddingToken(id) || ItemId.isWeddingRing(id)
                || (id >= ItemId.NORMAL_WEDDING_TICKET_CATHEDRAL && id <= ItemId.PREMIUM_WEDDING_TICKET_CATHEDRAL)
                || id == ItemId.NAME_CHANGE || id == ItemId.WORLD_TRANSFER) return false;
        if (item instanceof Equip equip) {
            if (item.getInventoryType() != InventoryType.EQUIP || quantity != 1
                    || equip.getRingId() >= 0 || equip.getSfTrace() != 0) return false;
            int gender = ItemId.getGender(id);
            if (gender != 2 && gender != recipientGender) return false;
        } else if (item.getInventoryType() != InventoryType.CASH || item.getItemType() != 2) {
            return false;
        }
        var info = ItemInformationProvider.getInstance();
        return info.itemExists(id) && info.isCash(id) && !info.isDropRestricted(id)
                && !info.isAccountRestricted(id) && !info.isQuestItem(id);
    }

    static boolean current(TradeOffer offer, int recipientGender) {
        Item source = offer.inventory().getItem(offer.slot());
        return offer.current() && allowed(source, offer.item().getQuantity(), recipientGender);
    }

    // CRC 仅用于对齐客户端所见的行。是否成交仍由原物引用、状态、双方金额与格位等校验决定。
    static int checksum(Item quote) {
        CRC32 crc = new CRC32();
        int id = quote.getItemId();
        for (int shift = 0; shift < Integer.SIZE; shift += Byte.SIZE) crc.update(id >>> shift);
        crc.update(quote.getQuantity());
        crc.update(quote.getQuantity() >>> 8);
        crc.update(quote.getPosition());
        return (int) crc.getValue();
    }

    static Trade.Confirmation readConfirmation(InPacket p, List<TradeOffer> offers) {
        if (p.available() < 1) return null;
        int count = p.readUnsignedByte();
        if (count > SLOTS || count != offers.size()
                || p.available() != count * 2 * Integer.BYTES + Trade.Confirmation.BYTES) return null;
        var ordered = offers.stream().map(TradeOffer::item).sorted(Comparator.comparingInt(Item::getPosition)).toList();
        for (Item quote : ordered) {
            if (p.readInt() != quote.getItemId() || p.readInt() != checksum(quote)) return null;
        }
        return new Trade.Confirmation(p.readInt(), p.readInt(), p.readLong(), p.readLong());
    }
}
