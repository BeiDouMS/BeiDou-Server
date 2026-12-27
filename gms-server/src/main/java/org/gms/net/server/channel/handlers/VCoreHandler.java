/* V 矩阵 0x3770。保留旧列表前缀，在完整尾段中携带实例、锁定和 282 点数。 */
package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.SkillFactory;
import org.gms.client.inventory.VCoreSkillEntry;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.OutPacket;
import org.gms.net.packet.Packet;
import org.gms.service.VCoreService;
import org.gms.service.VCoreSpecial;
import org.gms.service.VCoreCatalog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** V 核心请求处理器：0/1/2/3/4/5/6/7/9/10/11/13/14 全实现。 */
public final class VCoreHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(VCoreHandler.class);

    private static final int ACTION_EQUIP = 0;
    private static final int ACTION_UNEQUIP = 1;
    private static final int ACTION_MOVE = 2;
    private static final int ACTION_LIST = 3;
    private static final int ACTION_ENHANCE = 4;
    private static final int ACTION_DECOMPOSE = 5;
    private static final int ACTION_DECOMPOSE_BATCH = 6;
    private static final int ACTION_CRAFT = 7;
    private static final int ACTION_ENHANCE_SLOT = 9;
    private static final int ACTION_UNLOCK_SLOT = 10;
    private static final int ACTION_RESET_SLOT = 11;
    private static final int ACTION_LOCK = 13;
    private static final int ACTION_UNLOCK = 14;

    private static final int ACTION_LEVEL = 15;
    private static final int ACTION_GEMS = 16;
    private static final int ACTION_SPECIAL = 17;
    private static final int EVENT_SPECIAL = 18;
    private static final int LIST_EXTENSION = 0x564D3201;

    @Override
    public void handlePacket(InPacket p, Client c) {
        Character chr = c == null ? null : c.getPlayer();
        if (chr == null || p.available() < 4) return;
        int action = p.readInt();
        if (!c.tryacquireClient()) {
            c.sendPacket(result(action, VCoreService.CODE_INVALID_STATE, 0));
            return;
        }
        try {
            if (c.getPlayer() != chr) return;
            if (action == ACTION_LIST) {
                c.sendPacket(listPacket(chr));
                return;
            }
            int code;
            synchronized (chr) {
                code = !chr.isAlive() || chr.getLevel() < 200 || !VCoreService.loadOnce(chr.getId())
                        ? VCoreService.CODE_INVALID_STATE : operation(chr, action, p);
            }
            c.sendPacket(result(action, code, 0));
            c.sendPacket(listPacket(chr));
            if (code == VCoreService.CODE_OK && (action == ACTION_EQUIP || action == ACTION_UNEQUIP
                    || action == ACTION_MOVE || action == ACTION_ENHANCE || action == ACTION_ENHANCE_SLOT
                    || action == ACTION_RESET_SLOT || action == ACTION_LEVEL || action == ACTION_SPECIAL)) {
                try {
                    chr.refreshCombatProfile();
                    chr.sendCombatPanelStats();
                } catch (RuntimeException failure) {
                    log.warn("[V核心] 角色面板刷新失败 cid={}", chr.getId(), failure);
                }
            }
        } catch (RuntimeException e) {
            log.error("[V核心] 处理失败 cid={}", chr.getId(), e);
            c.sendPacket(result(action, VCoreService.CODE_INVALID_STATE, 0));
        } finally {
            c.releaseClient();
        }
    }

    static int operation(Character chr, int action, InPacket p) {
        final int bad = VCoreService.CODE_INVALID_STATE;
        int cid = chr.getId();
        if (action == ACTION_SPECIAL) {
            if (p.available() != 24) return bad;
            return VCoreSpecial.change(chr, p.readInt(), p.readInt(), p.readInt(), p.readInt(), p.readLong());
        }
        if (action == ACTION_GEMS) {
            if (p.available() != 18) return bad;
            return VCoreService.openGemstones(chr, p.readShort(), p.readInt(), p.readInt(), p.readInt(), p.readInt());
        }
        if (action == ACTION_LEVEL) {
            if (p.available() != 12) return bad;
            return VCoreService.upgrade(chr, p.readInt(), p.readInt(), p.readInt());
        }
        if (p.available() < 4 || VCoreService.refresh(chr).isEmpty()) return bad;
        int id = p.readInt();
        if (action == ACTION_DECOMPOSE_BATCH) {
            if (id < 1 || id > 100 || p.available() != id * 4) return bad;
            List<Integer> ids = new ArrayList<>(id);
            for (int i = 0; i < id; i++) ids.add(p.readInt());
            return VCoreService.decomposeBatch(cid, ids) > 0 ? VCoreService.CODE_OK : bad;
        }
        // 旧客户端扩栏请求不能当作扣点强化。083 的 25 个兼容槽均可直接使用。
        if (action == ACTION_UNLOCK_SLOT) return bad;
        if (action == ACTION_ENHANCE_SLOT || action == ACTION_RESET_SLOT) {
            if (p.available() != 0) return bad;
            return action == ACTION_RESET_SLOT ? VCoreService.resetSlot(cid, id) : VCoreService.enhanceSlot(chr, id);
        }
        VCoreSkillEntry source = VCoreService.findById(cid, id);
        if (source == null || VCoreService.expiredLegacy(source) || source.getSlot() == VCoreCatalog.ACTIVE) return VCoreService.CODE_NOT_FOUND;
        return switch (action) {
            case ACTION_EQUIP -> {
                if (p.available() != 12 || !VCoreService.legacyAllowed(chr, source)) yield bad;
                int old = p.readInt();
                if (p.readInt() != 0) yield bad;
                yield VCoreService.equip(cid, id, old, p.readInt());
            }
            case ACTION_UNEQUIP -> p.available() == 4 && p.readInt() == 0
                    ? VCoreService.unequip(cid, id) : bad;
            case ACTION_MOVE -> p.available() == 4 ? VCoreService.moveCore(cid, id, p.readInt()) : bad;
            case ACTION_ENHANCE -> {
                if (p.available() < 8 || !VCoreService.legacyAllowed(chr, source)) yield bad;
                int n = p.readInt();
                if (n <= 0 || n > 100 || p.available() != n * 4) yield bad;
                List<Integer> materials = new ArrayList<>(n);
                for (int i = 0; i < n; i++) materials.add(p.readInt());
                yield VCoreService.enhance(cid, id, materials);
            }
            case ACTION_DECOMPOSE -> p.available() == 0 && VCoreService.decompose(cid, id) > 0
                    ? VCoreService.CODE_OK : bad;
            case ACTION_CRAFT -> p.available() == 0 ? VCoreService.craftFrom(chr, id) : bad;
            case ACTION_LOCK, ACTION_UNLOCK -> p.available() == 0
                    ? VCoreService.setLock(cid, id, action == ACTION_LOCK) : bad;
            default -> bad;
        };
    }

    public static Packet listPacket(int characterId) {
        return listPacket(characterId, 0, Map.of());
    }

    public static Packet listPacket(Character chr) {
        if (chr == null) return listPacket(0);
        int cid = chr.getId();
        if (!VCoreService.loadOnce(cid)) return listPacket(cid);
        return listPacket(cid, VCoreService.remainingMatrixPoints(chr), VCoreService.refresh(chr));
    }

    private static Packet listPacket(int cid, int available, Map<Integer, VCoreCatalog.Core> definitions) {
        List<VCoreSkillEntry> rows = new ArrayList<>();
        for (var core : definitions.values()) {
            int level = VCoreService.permanentLevel(cid, core);
            if (level < 1) continue;
            rows.add(new VCoreSkillEntry(core.template(), level, 0, core.skill(), 0, 0, -1L,
                    VCoreCatalog.ACTIVE, -1, 0));
            // 关联技能独立限制本地效果等级，不占矩阵槽，也不会在面板重复绘制。
            for (int child : VCoreCatalog.linked(core.template())) {
                var skill = SkillFactory.getSkill(child);
                if (skill == null || skill.getMaxLevel() < 1) continue;
                int max = Math.min(30, skill.getMaxLevel());
                rows.add(new VCoreSkillEntry(core.template(), Math.min(max, VCoreService.displayLevel(cid, core)), max, child, 0, 0, -1L, 7, -1, 0));
            }
        }
        for (var e : VCoreService.getCores(cid)) {
            if ((e.getSlot() == 1 || e.getSlot() == 2) && !VCoreService.expiredLegacy(e)) rows.add(e);
        }
        if (!definitions.isEmpty()) VCoreSpecial.appendViews(cid, rows, System.currentTimeMillis());
        OutPacket out = OutPacket.create(SendOpcode.VCORE_LIST);
        out.writeInt(rows.size());
        for (var e : rows) {
            out.writeInt(e.getVcoreid());
            out.writeByte(e.getSlot());
            out.writeByte(e.getLevel());
            out.writeInt(e.getSkill1());
            out.writeInt(e.getSkill2());
            out.writeInt(e.getSkill3());
            out.writeInt(e.getIndex());
        }
        out.writeInt(VCoreService.getFragments(cid));
        out.writeInt(Math.max(0, available));
        out.writeInt(LIST_EXTENSION);
        out.writeInt(VCoreService.points(cid));
        int[] ext = VCoreService.getSlotExtend(cid);
        for (var e : rows) {
            if (e.getSlot() >= 4) {
                out.writeInt(0);
                out.writeByte(e.getLock());
                out.writeByte(e.getSlot() == 7 ? e.getExp() : 1);
                out.writeByte(e.getSlot() == 7 ? 0 : e.getExp());
                out.writeByte(0);
                continue;
            }
            boolean modern = e.getSlot() == VCoreCatalog.ACTIVE;
            int limit = modern ? definitions.get(e.getVcoreid()).limit() : VCoreService.MAX_LEVEL;
            out.writeInt(modern ? 0 : e.getInstanceId());
            out.writeByte(e.getLock());
            out.writeByte(limit);
            out.writeByte(modern && e.getLevel() < limit ? VCoreCatalog.cost(e.getLevel() + 1) : 0);
            out.writeByte(e.getIndex() < 0 || e.getIndex() >= ext.length ? 0 : ext[e.getIndex()]);
        }
        return out;
    }

    /** VCORE_RESULT：int action + int code + int vcoreid。 */
    public static Packet effect(int skill, int durationSeconds) {
        return result(EVENT_SPECIAL, durationSeconds, skill);
    }

    private static Packet result(int action, int code, int vcoreid) {
        OutPacket out = OutPacket.create(SendOpcode.VCORE_RESULT);
        out.writeInt(action);
        out.writeInt(code);
        out.writeInt(vcoreid);
        return out;
    }
}
