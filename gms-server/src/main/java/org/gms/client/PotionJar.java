package org.gms.client;

import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ModifyInventory;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.OutPacket;
import org.gms.net.server.channel.handlers.EnhanceConfig7;
import org.gms.server.ItemInformationProvider;
import org.gms.server.StatEffect;
import org.gms.util.PacketCreator;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** 每角色一个药剂罐。复用角色自定义存档，不逐瓶保存全背包。 */
public final class PotionJar {
    public static final byte ACTION = 23;
    public static final short AREA = -30582;
    private static final String PREFIX = "jar1:";
    private static final int SHOP = 1, PICKUP = 2, PERCENT = 4, DETAIL = 8;
    private static final int READ = 0, FILL = 1, USE_HP = 2, USE_MP = 3, SETTINGS = 4, AUTO = 5;
    private static final int STEP = 1_000_000, MAX_LEVEL = 9;
    private int level;
    private long hp, mp;
    private int revision;
    private int flags = DETAIL;
    private boolean available = true;

    // 不向地图脚本发布私有记录。遇到其他用途占用、未知版本或损坏时保留原串并拒绝修改。
    public void load(Map<Short, String> areas) {
        if (!areas.containsKey(AREA)) return;
        available = false;
        String value = areas.get(AREA);
        if (value == null || !value.startsWith(PREFIX)) return;
        String[] fields = value.substring(PREFIX.length()).split(":", -1);
        if (fields.length != 3 && fields.length != 4) return;
        try {
            long h = Long.parseLong(fields[0]), m = Long.parseLong(fields[1]);
            int f = Integer.parseInt(fields[2]);
            if (h < 0 || m < 0 || (f & ~15) != 0) return;
            int rank = fields.length == 3 ? 0 : Integer.parseInt(fields[3]);
            if (rank < 0 || rank > MAX_LEVEL) return;
            level = rank;
            hp = h;
            mp = m;
            flags = f;
            areas.remove(AREA);
            available = true;
        } catch (NumberFormatException ignored) {
            // 保留原记录。
        }
    }

    public synchronized String save() {
        return !available || (hp == 0 && mp == 0 && flags == DETAIL && level == 0) ? null
                : PREFIX + hp + ":" + mp + ":" + flags + (level == 0 ? "" : ":" + level);
    }

    synchronized int capacity() {
        return (level + 1) * STEP;
    }

    // 超过新上限的历史存量照常可用。只有新增的那一侧需要满足容量限制。
    private boolean fits(long h, long m, Gain g) {
        return g != null && (g.hp == 0 || g.hp <= capacity() - h) && (g.mp == 0 || g.mp <= capacity() - m);
    }

    private static boolean usable(Item item, long now) {
        return item != null && item.getQuantity() > 0 && (item.getFlag() & ItemConstants.LOCK) == 0
                && (item.getExpiration() == -1 || item.getExpiration() > now);
    }

    public String expand(Character chr, short source, int id, short target, int targetId) {
        if (id != 5821000 || (targetId != 5820000 && targetId != 5820001)
                || target == source || source <= 0 || target <= 0) return "请选择有效的扩容器和药罐。";
        Inventory cash = chr.getInventory(InventoryType.CASH);
        ModifyInventory change;
        synchronized (chr) {
            cash.lockInventory();
            try {
                synchronized (this) {
                    Item tool = cash.getItem(source), jar = cash.getItem(target);
                    long now = System.currentTimeMillis();
                    if (!available || chr.getAreaInfos().containsKey(AREA) || !chr.isAlive()
                            || source > cash.getSlotLimit() || target > cash.getSlotLimit()
                            || !usable(tool, now) || tool.getItemId() != id || tool.getPosition() != source
                            || tool.getItemType() != 2 || jar == null || jar.getItemType() != 2 || jar.getPosition() != target
                            || !usable(jar, now) || jar.getItemId() != targetId) return "药罐或扩容器已变动、锁定或过期。";
                    if (level >= MAX_LEVEL) return "药罐容量已达上限。";
                    cash.removeItem(source, (short) 1, false);
                    change = new ModifyInventory(tool.getQuantity() == 0 ? 3 : 1, tool);
                    level++;
                    revision++;
                }
            } finally {
                cash.unlockInventory();
            }
        }
        chr.sendPacket(PacketCreator.modifyInventory(false, List.of(change)));
        reply(chr, (short) 0, AUTO, 1);
        return null;
    }

    private static boolean ownsJar(Character chr) {
        Inventory cash = chr.getInventory(InventoryType.CASH);
        long now = System.currentTimeMillis();
        for (Item item : cash.list()) {
            int id = item.getItemId();
            if ((id == 5820000 || id == 5820001) && item.getQuantity() > 0
                    && (item.getExpiration() <= 0 || item.getExpiration() > now)) return true;
        }
        return false;
    }

    private record Gain(long hp, long mp) {}

    private static Gain gain(Character chr, int id, int qty, boolean percent) {
        if (qty <= 0 || id / 10000 != EnhanceConfig7.POTION_PREFIX) return null;
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        if (ii.isQuestItem(id)) return null;
        StatEffect e = ii.getItemEffect(id);
        if (e == null || (!percent && (e.getHpRate() > 0 || e.getMpRate() > 0))) return null;
        long h = e.getHp() + (long) (chr.getCurrentMaxHp() * e.getHpRate());
        long m = e.getMp() + (long) (chr.getCurrentMaxMp() * e.getMpRate());
        if (h < 0 || m < 0 || (h == 0 && m == 0)) return null;
        // 扩展底图及离线预览均按 100% 入罐，旧 action 18 的直接喝药才乘 1.2。
        if (h > Long.MAX_VALUE / qty || m > Long.MAX_VALUE / qty) return null;
        return new Gain(h * qty, m * qty);
    }

    public boolean autoFillItem(Character chr, Item item, boolean pickup) {
        if (item == null || (item.getFlag() & ItemConstants.LOCK) != 0 || item.getExpiration() > 0) return false;
        return autoFill(chr, item.getItemId(), item.getQuantity(), pickup);
    }

    // 仅从购买、正向脚本奖励和地面拾取调用。拒绝时调用方沿用原入包路径。
    public boolean autoFill(Character chr, int id, short qty, boolean pickup) {
        int source = pickup ? PICKUP : SHOP;
        if (id / 10000 != EnhanceConfig7.POTION_PREFIX || qty <= 0) return false;
        synchronized (this) {
            if (!available || (flags & source) == 0) return false;
        }
        if (!ownsJar(chr) || chr.getAreaInfos().containsKey(AREA)) return false;
        synchronized (this) {
            if ((flags & source) == 0) return false;
            Gain g = gain(chr, id, qty, (flags & PERCENT) != 0);
            if (!fits(hp, mp, g)) return false;
            hp += g.hp;
            mp += g.mp;
            revision++;
            reply(chr, (short) 0, AUTO, 1);
            return true;
        }
    }

    private record Entry(Item item, short qty) {}

    // 一个请求携带整批“格号、ID、数量”。校验完所有格才扣除，拒绝重复格及过期的客户端快照。
    private boolean fill(Character chr, Inventory inv, InPacket in, int count) {
        if (count < 1 || count > 192 || in.available() != count * 8) return false;
        var slots = new HashSet<Short>();
        List<Entry> batch = new ArrayList<>(count);
        long h = hp, m = mp;
        for (int i = 0; i < count; i++) {
            short slot = in.readShort();
            int id = in.readInt();
            short qty = in.readShort();
            if (slot <= 0 || slot > inv.getSlotLimit() || !slots.add(slot)) return false;
            Item item = inv.getItem(slot);
            if (item == null || item.getPosition() != slot || item.getItemType() != 2 || item.getItemId() != id || qty <= 0 || qty > item.getQuantity()
                    || (item.getFlag() & ItemConstants.LOCK) != 0
                    || (item.getExpiration() > 0 && item.getExpiration() <= System.currentTimeMillis())) return false;
            Gain g = gain(chr, id, qty, true);
            if (!fits(h, m, g)) return false;
            h += g.hp;
            m += g.mp;
            batch.add(new Entry(item, qty));
        }
        List<ModifyInventory> changes = new ArrayList<>(100);
        for (Entry e : batch) {
            inv.removeItem(e.item.getPosition(), e.qty, false);
            changes.add(new ModifyInventory(e.item.getQuantity() == 0 ? 3 : 1, e.item));
        }
        hp = h;
        mp = m;
        revision++;
        for (int i = 0; i < count; i += 100)
            chr.sendPacket(PacketCreator.modifyInventory(false, changes.subList(i, Math.min(i + 100, count))));
        return true;
    }

    public void request(Character chr, InPacket in, short token, int expected, short count, short options, byte op) {
        if (token <= 0 || op < READ || op > SETTINGS || (op != FILL && (count != 0 || in.available() != 0))) return;
        if (!available || !ownsJar(chr) || chr.getAreaInfos().containsKey(AREA)) {
            reply(chr, token, op, 2);
            return;
        }
        // 与同步角色存档互斥。获取背包、生命属性锁后再进入药剂罐，避免反向等待。
        synchronized (chr) {
            Inventory use = chr.getInventory(InventoryType.USE);
            boolean heal = op == USE_HP || op == USE_MP;
            if (op == FILL) use.lockInventory();
            if (heal) {
                chr.effLock.lock();
                chr.statWlock.lock();
            }
            try {
                synchronized (this) {
                    boolean ok = op == READ;
                    if (expected == revision) {
                        if (op == FILL) ok = fill(chr, use, in, count);
                        if (op == SETTINGS && (options & ~15) == 0) {
                            flags = options;
                            revision++;
                            ok = true;
                        }
                        if (heal && chr.hp > 0) {
                            int used = chr.recoverFromJar(op == USE_HP, op == USE_HP ? hp : mp);
                            if (used > 0) {
                                if (op == USE_HP) hp -= used;
                                else mp -= used;
                                revision++;
                                ok = true;
                            }
                        }
                    }
                    reply(chr, token, op, ok ? 1 : 0);
                }
            } finally {
                if (heal) {
                    chr.statWlock.unlock();
                    chr.effLock.unlock();
                }
                if (op == FILL) use.unlockInventory();
            }
        }
    }

    // 令牌 0 用于自动填充和扩容推送。
    private synchronized void reply(Character chr, short token, int op, int result) {
        OutPacket p = OutPacket.create(SendOpcode.ENHANCE_RESULT);
        p.writeByte(ACTION);
        p.writeByte(result);
        p.writeShort(0x4A31);
        p.writeShort(token);
        p.writeByte(op);
        p.writeInt(revision);
        p.writeLong(hp);
        p.writeLong(mp);
        p.writeByte(flags);
        p.writeInt(capacity());
        chr.sendPacket(p);
    }
}
