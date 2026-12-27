package org.gms.service;

import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.NirvanaFlame;

import java.nio.ByteBuffer;
import java.util.Base64;
import java.util.zip.CRC32;

/** 旧版 auctionitems.gmlog 一直写空串。新记录使用版本前缀和定长字段，不覆盖旧文本。 */
final class AuctionMetadata {
    private static final String PREFIX = "XYA1:";
    private static final int COMMON = Long.BYTES + Integer.BYTES;
    private static final int EQUIP = 19 * Short.BYTES + 3 * Integer.BYTES + 4 + 4 * Integer.BYTES + 2 * Short.BYTES;

    private AuctionMetadata() {}

    static String encode(Item item, long deposit) {
        if (deposit < 0) throw new IllegalArgumentException("negative deposit");
        ByteBuffer out = ByteBuffer.allocate(COMMON + (item instanceof Equip ? EQUIP : 0) + Integer.BYTES);
        out.putLong(deposit).putInt(item.getSN());
        if (item instanceof Equip e) {
            NirvanaFlame flame = e.getNirvanaFlame();
            out.putShort(flame.getNstr());
            out.putShort(flame.getNdex());
            out.putShort(flame.getNint());
            out.putShort(flame.getNluk());
            out.putShort(flame.getNhp());
            out.putShort(flame.getNmp());
            out.putShort(flame.getNwatk());
            out.putShort(flame.getNmatk());
            out.putShort(flame.getNwdef());
            out.putShort(flame.getNmdef());
            out.putShort(flame.getNacc());
            out.putShort(flame.getNavoid());
            out.putShort(flame.getNhands());
            out.putShort(flame.getNspeed());
            out.putShort(flame.getNjump());
            out.putShort(flame.getNbossDamage());
            out.putShort(flame.getNignorePDR());
            out.putShort(flame.getNtotalDamage());
            out.putShort(flame.getNallStat());
            out.putInt(e.getSoulEnchanter()).putInt(e.getSoulOption()).putInt(e.getSoulSkill());
            out.put(e.getSfBonusStreak()).put(e.getSfTrace()).put(e.getPotOptionLevel()).put(e.getAddOptionLevel());
            out.putInt(e.getArcLevel()).putInt(e.getArcExp()).putInt(e.getAutLevel()).putInt(e.getAutExp());
            out.putShort(e.getArc()).putShort(e.getAut());
        }
        out.putInt(checksum(out.array()));
        return PREFIX + Base64.getEncoder().encodeToString(out.array());
    }

    private static int checksum(byte[] raw) {
        CRC32 crc = new CRC32();
        crc.update(raw, 0, raw.length - 4);
        return (int) crc.getValue();
    }

    /** 旧拍卖没有收款记录，不能无凭据额外赠送保证金。格式损坏时禁止低配还原。 */
    static long restore(String value, Item item) {
        if (value == null || value.isEmpty()) return 0;
        if (!value.startsWith(PREFIX) || value.length() > 255) return -1;
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(value.substring(PREFIX.length()));
        } catch (IllegalArgumentException invalid) {
            return -1;
        }
        int length = COMMON + (item instanceof Equip ? EQUIP : 0) + Integer.BYTES;
        if (raw.length != length) return -1;
        ByteBuffer in = ByteBuffer.wrap(raw);
        if (in.getInt(length - 4) != checksum(raw)) return -1;
        long deposit = in.getLong();
        if (deposit < 0) return -1;
        item.setSN(in.getInt());
        if (item instanceof Equip e) {
            NirvanaFlame flame = new NirvanaFlame();
            flame.setNstr(in.getShort());
            flame.setNdex(in.getShort());
            flame.setNint(in.getShort());
            flame.setNluk(in.getShort());
            flame.setNhp(in.getShort());
            flame.setNmp(in.getShort());
            flame.setNwatk(in.getShort());
            flame.setNmatk(in.getShort());
            flame.setNwdef(in.getShort());
            flame.setNmdef(in.getShort());
            flame.setNacc(in.getShort());
            flame.setNavoid(in.getShort());
            flame.setNhands(in.getShort());
            flame.setNspeed(in.getShort());
            flame.setNjump(in.getShort());
            flame.setNbossDamage(in.getShort());
            flame.setNignorePDR(in.getShort());
            flame.setNtotalDamage(in.getShort());
            flame.setNallStat(in.getShort());
            e.setNirvanaFlame(flame);
            e.setSoulEnchanter(in.getInt());
            e.setSoulOption(in.getInt());
            e.setSoulSkill(in.getInt());
            e.setSfBonusStreak(in.get());
            e.setSfTrace(in.get());
            e.setPotOptionLevel(in.get());
            e.setAddOptionLevel(in.get());
            e.setArcLevel(in.getInt());
            e.setArcExp(in.getInt());
            e.setAutLevel(in.getInt());
            e.setAutExp(in.getInt());
            e.setArc(in.getShort());
            e.setAut(in.getShort());
        }
        return deposit;
    }
}
