/*
 * 公会技能服务端数据层 —— 197 TMS280 → s9 移植（2026-12-01 完整功能版）。
 *
 * 权威源（只读实读，行号对应 197 源）：
 *   - src/handling/world/guild/MapleGuild.java:214
 *       SELECT * FROM guildskills WHERE guildid = ?
 *   - MapleGuild.java:219       skillId < 91000000 → 非公会技能
 *   - MapleGuild.java:227       new MapleGuildSkill(skillId, level, timestamp, purchaser, "")
 *   - MapleGuild.java:486-502   DELETE+INSERT 全量覆盖写（changed_skills 脏标记）
 *   - MapleGuild.java:1197-1210 activateSkill：冷却/永久判定 + timestamp 刷新 + activator
 *   - MapleGuild.java:1212-1228 resetSkill：清空全部技能 + 扣 50000 GP + 广播
 *   - MapleGuild.java:1246-1269 purchaseSkill：getEffect(当前+1)、reqGuildLevel/maxLevel 校验、
 *                               period<=0→timestamp=-1 否则 now+period*60000、广播
 *   - MapleGuildSkill.java:8-12 skillID/purchaser/activator/timestamp/level
 *   - 关键证伪：197 购买**不扣 GP**（全路径无 gainGP）；s9 旧注释"GP消耗TODO"是误读，已删。
 *
 * 技能模板：来自 SkillFactory.getSkill(9100段).getEffect(level)，由 197 wz/Skill.wz/9100.img.xml
 *   导入 s9 后走 common 公式求值（StatEffect.loadVSkillEffectFromCommon，2026-12-01 补
 *   period/reqGuildLevel/level 字段）。KNOWN_SKILLS 占位表已删除。
 *
 * 诚实降级（Plan 已确认）：
 *   - 公会等级门槛：197 getLevel()=calculateLevel()，s9 GuildsDO 无 level 字段、无等价算法，
 *     故 reqGuildLevel 门槛校验跳过并记 INFO 日志；eq level（effect.getLevel()<=当前级）仍校验。
 *   - resetSkill 按 197 **实际行为**（清空全部技能 + 扣 50000 GP），不按 197 源码里构造却未用的
 *     newList 保留等级意图（Plan 已拍板）。
 *   - 协议层：保持 s9 私有 opcode 0x3790/3791/3792，不改对外字段序（客户端不动）；
 *     activator 落 DB 与内存，LIST 广播字段序由 GuildSkillHandler 决定。
 */
package org.gms.service;

import org.gms.dao.JdbcStatements;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.server.StatEffect;
import org.gms.util.DatabaseConnection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/** 公会技能数据服务（static 工具类；内存镜像 + DB 脏标记全量覆盖，对齐 197）。 */
public final class GuildSkillService {
    private static final Logger log = LoggerFactory.getLogger(GuildSkillService.class);

    /** 公会技能 ID 下限，197 MapleGuild.java:219 原值。 */
    public static final int MIN_GUILD_SKILL_ID = 91000000;
    /** resetSkill 扣 GP，197 MapleGuild.java:1218。 */
    private static final int RESET_GP_COST = 50000;

    public static final int CODE_OK = 0;
    public static final int CODE_NO_PERMISSION = 1;
    public static final int CODE_NO_POINTS = 2;
    public static final int CODE_MAX_LEVEL = 3;
    public static final int CODE_NO_SKILL = 4;      // 技能模板不存在（SkillFactory 无该 id）

    /** 公会 id → (skillId → 技能信息) 内存镜像，首次访问从 DB 加载。 */
    private static final ConcurrentHashMap<Integer, Map<Integer, GuildSkillInfo>> CACHE = new ConcurrentHashMap<>();
    /** 脏标记（197 changed_skills），purchase/activate/reset 后置脏，统一 flush 写回 DB。 */
    private static final java.util.Set<Integer> DIRTY = ConcurrentHashMap.newKeySet();

    private GuildSkillService() {
    }

    /** 单条公会技能信息：197 MapleGuildSkill 全 5 字段。 */
    public record GuildSkillInfo(int skillId, int level, long timestamp, String purchaser, String activator) {
    }

    public static boolean isGuildSkill(int skillId) {
        return skillId >= MIN_GUILD_SKILL_ID;
    }

    // ------------------------------------------------------------------ DB
    /** 从 DB 加载公会技能（197 MapleGuild.java:214-230）。 */
    private static Map<Integer, GuildSkillInfo> loadFromDb(int guildId) {
        Map<Integer, GuildSkillInfo> map = new TreeMap<>();
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(GuildSkillService.class, "loadFromDbSelectGuildskills"))) {
            ps.setInt(1, guildId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int skillId = rs.getInt("skillid");
                    if (skillId < MIN_GUILD_SKILL_ID) {
                        // 197 :219 是解散公会；s9 降级为跳过坏行 + warn（无解散语义）。
                        log.warn("[公会技能] 跳过非法 skillid={} guildId={}", skillId, guildId);
                        continue;
                    }
                    String activator = "";
                    try { activator = rs.getString("activator"); } catch (SQLException ignore) { /* 旧库未加列 */ }
                    map.put(skillId, new GuildSkillInfo(skillId, rs.getInt("level"), rs.getLong("timestamp"),
                            rs.getString("purchaser"), activator == null ? "" : activator));
                }
            }
        } catch (SQLException e) {
            log.error("[公会技能] 加载 guildId={} 失败", guildId, e);
        }
        return map;
    }

    /** 全量覆盖写回 DB（197 MapleGuild.java:486-502 DELETE + INSERT）。 */
    public static void flushToDb(int guildId) {
        if (!DIRTY.remove(guildId)) return;
        Map<Integer, GuildSkillInfo> map = CACHE.get(guildId);
        if (map == null) return;
        try (Connection con = DatabaseConnection.getConnection()) {
            try (PreparedStatement del = con.prepareStatement(JdbcStatements.sql(GuildSkillService.class, "flushToDbDeleteGuildskills"))) {
                del.setInt(1, guildId);
                del.executeUpdate();
            }
            try (PreparedStatement ins = con.prepareStatement(
                    JdbcStatements.sql(GuildSkillService.class, "flushToDbInsertGuildskills"))) {
                ins.setInt(1, guildId);
                for (GuildSkillInfo j : map.values()) {
                    ins.setInt(2, j.skillId());
                    ins.setByte(3, (byte) j.level());
                    ins.setLong(4, j.timestamp());
                    ins.setString(5, j.purchaser() == null ? "" : j.purchaser());
                    ins.setString(6, j.activator() == null ? "" : j.activator());
                    ins.executeUpdate();
                }
            }
            log.info("[公会技能] guildId={} 落库技能数={}", guildId, map.size());
        } catch (SQLException e) {
            log.error("[公会技能] guildId={} 落库失败", guildId, e);
            DIRTY.add(guildId); // 落库失败保持脏，下次重试
        }
    }

    private static Map<Integer, GuildSkillInfo> view(int guildId) {
        Map<Integer, GuildSkillInfo> m = CACHE.computeIfAbsent(guildId, k -> new TreeMap<>(loadFromDb(k)));
        return m;
    }

    public static List<GuildSkillInfo> getSkills(int guildId) {
        Map<Integer, GuildSkillInfo> m = view(guildId);
        if (m.isEmpty()) return Collections.emptyList();
        return Collections.unmodifiableList(new ArrayList<>(m.values()));
    }

    public static int getSkillLevel(int guildId, int skillId) {
        GuildSkillInfo info = view(guildId).get(skillId);
        return info == null ? 0 : info.level();
    }

    // ------------------------------------------------------------------ 业务
    /**
     * 购买技能（197 MapleGuild.java:1246-1269）。
     * 197 购买不扣 GP；reqGuildLevel 门槛因 s9 无公会等级字段跳过（记日志）；
     * effect.getLevel() <= 当前级 拒绝；period<=0 → timestamp=-1，否则 now+period*60000。
     */
    public static int purchaseSkill(int guildId, int skillId, String purchaser) {
        if (!isGuildSkill(skillId)) return CODE_NO_PERMISSION;
        Skill skill = SkillFactory.getSkill(skillId);
        if (skill == null) {
            log.warn("[公会技能] 技能模板不存在 skillId={}（9100.img.xml 未加载？）", skillId);
            return CODE_NO_SKILL;
        }
        int cur = getSkillLevel(guildId, skillId);
        StatEffect effect = skill.getEffect(cur + 1);
        if (effect == null) return CODE_MAX_LEVEL;
        if (effect.getReqGuildLevel() > 0) {
            // s9 无公会等级算法（Plan 已确认降级）：只记日志，不拦截。
            log.info("[公会技能] skillId={} 需要公会等级{}（s9 暂无等级字段，跳过门槛）",
                    skillId, effect.getReqGuildLevel());
        }
        if (effect.getLevel() <= cur) return CODE_MAX_LEVEL;

        long timestamp = effect.getPeriod() <= 0 ? -1L
                : System.currentTimeMillis() + effect.getPeriod() * 60000L;
        int[] code = {CODE_OK};
        Map<Integer, GuildSkillInfo> map = view(guildId);
        synchronized (map) {
            int now = getSkillLevel(guildId, skillId);
            if (effect.getLevel() <= now) { code[0] = CODE_MAX_LEVEL; return code[0]; }
            String who = purchaser == null ? "" : purchaser;
            map.put(skillId, new GuildSkillInfo(skillId, effect.getLevel(), timestamp, who, who));
        }
        DIRTY.add(guildId);
        log.info("[公会技能] 购买 guildId={} skillId={} level={} ts={}",
                guildId, skillId, effect.getLevel(), timestamp);
        return code[0];
    }

    /** 升级技能（s9 私有 mode=2；对齐 197 GuildHandler.java:476 newLevel=当前+delta）。 */
    public static int levelUpSkill(int guildId, int skillId) {
        if (!isGuildSkill(skillId)) return CODE_NO_PERMISSION;
        GuildSkillInfo old = view(guildId).get(skillId);
        // 升级复用购买链路取下一级 effect；保留原购买者（传原 purchaser，不覆盖）。
        return purchaseSkill(guildId, skillId, old == null ? "" : old.purchaser());
    }

    /** 激活技能（197 MapleGuild.java:1197-1210）。冷却中/永久技能不可激活。 */
    public static int activateSkill(int guildId, int skillId, String name) {
        if (!isGuildSkill(skillId)) return CODE_NO_PERMISSION;
        Map<Integer, GuildSkillInfo> map = view(guildId);
        synchronized (map) {
            GuildSkillInfo cur = map.get(skillId);
            if (cur == null) return CODE_NO_SKILL;
            Skill skill = SkillFactory.getSkill(skillId);
            if (skill == null) return CODE_NO_SKILL;
            StatEffect effect = skill.getEffect(cur.level());
            if (effect == null) return CODE_NO_SKILL;
            if (cur.timestamp() > System.currentTimeMillis() || effect.getPeriod() <= 0) {
                return CODE_NO_PERMISSION; // 冷却中或永久技能，197 :1203
            }
            long ts = System.currentTimeMillis() + effect.getPeriod() * 60000L;
            map.put(skillId, new GuildSkillInfo(skillId, cur.level(), ts, cur.purchaser(),
                    name == null ? "" : name));
            DIRTY.add(guildId); // 197 未标脏（:1197-1210 无 changed_skills），s9 补上避免到期时间丢库
            log.info("[公会技能] 激活 guildId={} skillId={} activator={} ts={}", guildId, skillId, name, ts);
            return CODE_OK;
        }
    }

    /**
     * 重置技能（197 MapleGuild.java:1212-1228）。
     * 按 197 实际行为：清空全部公会技能 + 扣 50000 GP（Plan 已拍板，不按未用的 newList 意图）。
     *
     * @return CODE_OK / CODE_NO_POINTS（GP不足或空）
     */
    public static int resetSkill(int guildId, long currentGp) {
        Map<Integer, GuildSkillInfo> map = view(guildId);
        synchronized (map) {
            if (map.isEmpty() || currentGp < RESET_GP_COST) return CODE_NO_POINTS;
            map.clear();
            DIRTY.add(guildId);
            log.info("[公会技能] 重置 guildId={} 清空全部技能，应扣GP={}（GP扣减由 handler/调用方执行）",
                    guildId, RESET_GP_COST);
            return CODE_OK;
        }
    }

    /** 删除某公会全部技能记录（解散公会时调用，197 MapleGuild.java:518-520）。 */
    public static void deleteGuild(int guildId) {
        CACHE.remove(guildId);
        DIRTY.remove(guildId);
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(GuildSkillService.class, "flushToDbDeleteGuildskills"))) {
            ps.setInt(1, guildId);
            ps.executeUpdate();
        } catch (SQLException e) {
            log.error("[公会技能] guildId={} 删除失败", guildId, e);
        }
    }
}
