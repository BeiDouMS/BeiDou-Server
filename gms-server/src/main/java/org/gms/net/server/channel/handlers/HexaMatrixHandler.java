/*
 * HEXA 矩阵（6 转）请求处理器 —— TMS 282.3 → s9 移植。
 *
 * 来源（均已实读，行号级）：
 *   - evidence/tms282/Tms282HexaMatrixRequest.java:10-16：C→S 0x0490 的 265 布局：
 *     int type；0=activate(coreId)、1=enforce(coreId,levels,costs)、2=stat(coreId,3 stats)、
 *     3=(coreId,weight)、5=(coreId,preset)、7=(cost,i32 n,...)、8=(str)。
 *   - evidence/tms282/Tms282HexaMatrixTranslators.java:41-46：S→C opcode 原生号
 *     （0x0271..0x0277，用户拍板，勿改）。
 *   - 模板：VCoreHandler.java:74-215（handlePacket switch + 私有包构造方法风格）。
 *
 * <p><b>C→S（RecvOpcode.HEXA_ACTION=0x0490，265 布局，照 TMS282 Request:43-50）</b>：
 * <pre>
 *   int type                            // 首 4 字节，Tms282HexaMatrixRequest.java:45
 *   type 0 激活：int coreId              // :11
 *   type 1 强化：int coreId, int levels, int costs  // :11-12
 *   type 2 属性：int coreId, int s1,s2,s3           // :12
 *   type 3 权重：int coreId + (weight 变长)         // :12（简化：仅读 coreId）
 *   type 5 preset：int coreId, int preset           // :13（简化：仅读 coreId）
 *   type 7 查询/开销：int cost, int n, ...          // :13（简化：读后回 information）
 *   type 8 字符串：变长 str                         // :13（简化：不读，回 information）
 * </pre>
 *
 * <p><b>S→C 下发包（lead 拍板简化布局，两端一致性优先，非 TMS282 完整变长表）</b>：
 * <pre>
 * 0x0274 HEXA_MATRIX_INFORMATION（开窗主动下发）：
 *   int skillCount, ×{ int skillId, int level, byte enabled, byte disabled }
 *   int statCount,  ×{ int preset, int coreId, int s1, int s2, int s3 }
 *   int fragments
 * 0x0272 HEXA_SKILL_UPDATE：int skillId, int level, byte enabled, byte disabled
 * 0x0273 HEXA_STAT_UPDATE：int preset, int coreId, int s1, int s2, int s3
 * 0x0271 HEXA_MESSAGE：int type, int msgType, int coreId
 * 0x0275 HEXA_MATRIX_ACTIVATE_RESULT：byte result（0 成功 / 非0 失败）
 * </pre>
 *
 * <p><b>诚实边界</b>：type 3/5/8 为简化实现（按 TMS282 读 coreId 后回 information），
 * 未实现权重/preset 细粒度状态；type 7 作为「开窗拉取信息」入口回 information。
 * 真机联调若客户端开窗走别的 type，只需在 handlePacket switch 补一个 case 指向 sendInformation。
 */
package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.HexaSkillUse;
import org.gms.client.SkillFactory;
import org.gms.constants.HexaMatrixConstants;
import org.gms.client.inventory.HexaSkill;
import org.gms.client.inventory.HexaStat;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.OutPacket;
import org.gms.net.packet.Packet;
import org.gms.service.HexaMatrixService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/** HEXA 矩阵请求处理器：0 激活 / 1 强化 / 2 属性 / 3 权重 / 5 preset / 7 / 8。 */
public final class HexaMatrixHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(HexaMatrixHandler.class);

    // type 常量（Tms282HexaMatrixRequest.java:11-13）
    private static final int TYPE_ACTIVATE = 0;
    private static final int TYPE_ENFORCE = 1;
    private static final int TYPE_STAT = 2;
    private static final int TYPE_WEIGHT = 3;
    private static final int TYPE_PRESET = 5;
    private static final int TYPE_QUERY = 7;
    private static final int TYPE_STRING = 8;

    @Override
    public void handlePacket(InPacket p, Client c) {
        final Character chr = c == null ? null : c.getPlayer();
        if (chr == null || p.available() < 4) {
            return;
        }
        final int cid = chr.getId();
        final int type = p.readInt();            // Tms282HexaMatrixRequest.java:45 首字段 i32 type
        log.info("[HEXA] 收到请求 cid={} type={} avail={}", cid, type, p.available());
        try {
            switch (type) {
                case TYPE_ACTIVATE -> handleActivate(c, chr, p);
                case TYPE_ENFORCE -> handleEnforce(c, chr, p);
                case TYPE_STAT -> handleStat(c, cid, p);
                case TYPE_WEIGHT -> handleWeight(c, cid, p);
                case TYPE_PRESET -> handlePreset(c, cid, p);
                case TYPE_QUERY -> handleQuery(c, cid, p);
                case TYPE_STRING -> handleString(c, cid, p);
                default -> {
                    log.warn("[HEXA] 未知 type={} cid={}（0..8 之外）", type, cid);
                    c.sendPacket(message(type, 1, 0));
                }
            }
        } catch (Exception e) {
            // 异常也回 ACTIVATE_RESULT 失败 + MESSAGE，便于客户端定位（仿 VCoreHandler:104-108）。
            log.error("[HEXA] 处理失败 cid={} type={}", cid, type, e);
            c.sendPacket(activateResult(1));
            c.sendPacket(message(type, 1, 0));
        }
    }

    /** type 0 激活：读 coreId，成功后回 ACTIVATE_RESULT(0) + 单技能 SKILL_UPDATE + 全量 INFORMATION。 */
    private static void handleActivate(Client c, Character chr, InPacket p) {
        int cid = chr.getId();
        if (p.available() < 4) {
            c.sendPacket(activateResult(1));
            return;
        }
        int coreId = resolveCore(p.readInt());
        int skillId = HexaMatrixConstants.getPrimaryConnectSkill(coreId);
        // 激活写入永久 30 级配置。不能将临时或未获得的主动技转成永久技能。
        int code = HexaSkillUse.isActive(skillId) && !permanentlyGranted(chr, skillId)
                ? HexaMatrixService.CODE_INVALID_STATE : HexaMatrixService.activate(cid, coreId);
        c.sendPacket(activateResult(code == HexaMatrixService.CODE_OK ? 0 : 1));
        c.sendPacket(message(TYPE_ACTIVATE, code, coreId));
        if (code == HexaMatrixService.CODE_OK) {
            // 客户端激活后即时拿到该 core 的 connectSkill（满级 30）。
            for (HexaSkill sk : HexaMatrixService.getSkills(cid)) {
                if (sk.getSkillId() == skillId) {
                    c.sendPacket(skillUpdate(sk));
                    break;
                }
            }
            c.sendPacket(information(cid));
        }
    }

    // 旧端传核心号，当前 XY 矩阵传图标对应技能号。仅适配唯一的主动技能映射。
    private static int resolveCore(int request) {
        int activeCore = HexaMatrixConstants.activeCoreId(request);
        return activeCore == 0 ? request : activeCore;
    }

    private static boolean permanentlyGranted(Character chr, int skillId) {
        var skill = SkillFactory.getSkill(skillId);
        if (skill == null || skill.getMaxLevel() <= 0) return false;
        var learned = chr.getSkills().get(skill);
        return learned != null && learned.expiration == -1
                && learned.skillLevel >= HexaMatrixConstants.MAX_HEXA_LEVEL;
    }

    /** type 1 强化：读 coreId + levels + costs（Tms282HexaMatrixRequest.java:12）。 */
    private static void handleEnforce(Client c, Character chr, InPacket p) {
        if (p.available() < 12) {
            c.sendPacket(message(TYPE_ENFORCE, HexaMatrixService.CODE_INVALID_STATE, 0));
            return;
        }
        int coreId = resolveCore(p.readInt());
        int levels = p.readInt();
        int costs = p.readInt();
        int skillId = HexaMatrixConstants.getPrimaryConnectSkill(coreId);
        int code = HexaSkillUse.isActive(skillId) && HexaSkillUse.level(chr, SkillFactory.getSkill(skillId)) == 0
                ? HexaMatrixService.CODE_INVALID_STATE : HexaMatrixService.enforce(chr.getId(), coreId, levels, costs);
        c.sendPacket(message(TYPE_ENFORCE, code, coreId));
    }

    /** type 2 属性：读 coreId + s1/s2/s3（Tms282HexaMatrixRequest.java:12）。 */
    private static void handleStat(Client c, int cid, InPacket p) {
        if (p.available() < 16) {
            c.sendPacket(message(TYPE_STAT, HexaMatrixService.CODE_INVALID_STATE, 0));
            return;
        }
        int coreId = p.readInt();                 // :12 coreId
        int s1 = p.readInt();                     // :12 stat1
        int s2 = p.readInt();                     // :12 stat2
        int s3 = p.readInt();                     // :12 stat3
        int code = HexaMatrixService.setStat(cid, coreId, s1, s2, s3);
        c.sendPacket(message(TYPE_STAT, code, coreId));
        if (code == HexaMatrixService.CODE_OK) {
            int preset = org.gms.constants.HexaMatrixConstants.getStatPreset(coreId);
            HexaStat st = HexaMatrixService.getStats(cid).get(preset);
            if (st != null) {
                c.sendPacket(statUpdate(st));
            }
            c.sendPacket(information(cid));
        }
    }

    /** type 3 权重：读 coreId（Tms282HexaMatrixRequest.java:12），简化回 information。 */
    private static void handleWeight(Client c, int cid, InPacket p) {
        if (p.available() < 4) {
            c.sendPacket(message(TYPE_WEIGHT, HexaMatrixService.CODE_INVALID_STATE, 0));
            return;
        }
        int coreId = p.readInt();
        log.debug("[HEXA] type3 权重（简化，不落状态）cid={} coreId={}", cid, coreId);
        c.sendPacket(message(TYPE_WEIGHT, HexaMatrixService.CODE_OK, coreId));
        c.sendPacket(information(cid));
    }

    /** type 5 preset：读 coreId + preset（Tms282HexaMatrixRequest.java:13），简化回 information。 */
    private static void handlePreset(Client c, int cid, InPacket p) {
        if (p.available() < 8) {
            c.sendPacket(message(TYPE_PRESET, HexaMatrixService.CODE_INVALID_STATE, 0));
            return;
        }
        int coreId = p.readInt();
        int preset = p.readInt();
        log.debug("[HEXA] type5 preset（简化，不落状态）cid={} coreId={} preset={}", cid, coreId, preset);
        c.sendPacket(message(TYPE_PRESET, HexaMatrixService.CODE_OK, coreId));
        c.sendPacket(information(cid));
    }

    /** type 7 查询/开销：开窗拉取信息入口（Tms282HexaMatrixRequest.java:13），回 information。 */
    private static void handleQuery(Client c, int cid, InPacket p) {
        if (p.available() >= 4) {
            p.readInt();                          // :13 cost（本版不校验消耗）
        }
        log.debug("[HEXA] type7 查询 -> information cid={}", cid);
        c.sendPacket(information(cid));
    }

    /** type 8 字符串：变长 str（Tms282HexaMatrixRequest.java:13），简化回 information。 */
    private static void handleString(Client c, int cid, InPacket p) {
        log.debug("[HEXA] type8 字符串（简化，不解析）cid={} avail={}", cid, p.available());
        c.sendPacket(message(TYPE_STRING, HexaMatrixService.CODE_OK, 0));
        c.sendPacket(information(cid));
    }

    /** 供登录/开窗主动调用：下发 HEXA 全量信息（0x0274）。 */
    public static void sendInformation(Client c) {
        if (c != null && c.getPlayer() != null) {
            c.sendPacket(information(c.getPlayer().getId()));
        }
    }

    // ========================================================================
    // 封包构造（lead 拍板简化布局，严格按契约顺序写；字段来源见 HexaSkill/HexaStat.encode）
    // ========================================================================

    /** 0x0274 HEXA_MATRIX_INFORMATION：skillCount + 技能列表 + statCount + 属性列表 + fragments。 */
    public static Packet information(int characterId) {
        OutPacket out = OutPacket.create(SendOpcode.HEXA_MATRIX_INFORMATION);
        java.util.List<HexaSkill> skills = HexaMatrixService.getSkills(characterId);
        out.writeInt(skills.size());
        for (HexaSkill sk : skills) {
            sk.encode(out);                       // skillId, level, byte enabled, byte disabled
        }
        Map<Integer, HexaStat> stats = HexaMatrixService.getStats(characterId);
        out.writeInt(stats.size());
        for (HexaStat st : stats.values()) {
            st.encode(out);                       // preset, coreId, s1, s2, s3
        }
        out.writeInt(HexaMatrixService.getFragments(characterId));
        return out;
    }

    /** 0x0272 HEXA_SKILL_UPDATE：skillId + level + byte enabled + byte disabled。 */
    private static Packet skillUpdate(HexaSkill sk) {
        OutPacket out = OutPacket.create(SendOpcode.HEXA_SKILL_UPDATE);
        sk.encode(out);
        return out;
    }

    /** 0x0273 HEXA_STAT_UPDATE：preset + coreId + s1 + s2 + s3。 */
    private static Packet statUpdate(HexaStat st) {
        OutPacket out = OutPacket.create(SendOpcode.HEXA_STAT_UPDATE);
        st.encode(out);
        return out;
    }

    /** 0x0271 HEXA_MESSAGE：int type + int msgType + int coreId。 */
    private static Packet message(int type, int msgType, int coreId) {
        OutPacket out = OutPacket.create(SendOpcode.HEXA_MESSAGE);
        out.writeInt(type);
        out.writeInt(msgType);
        out.writeInt(coreId);
        return out;
    }

    /** 0x0275 HEXA_MATRIX_ACTIVATE_RESULT：byte result（0 成功 / 非0 失败）。 */
    private static Packet activateResult(int result) {
        OutPacket out = OutPacket.create(SendOpcode.HEXA_MATRIX_ACTIVATE_RESULT);
        out.writeByte(result);
        return out;
    }
}
