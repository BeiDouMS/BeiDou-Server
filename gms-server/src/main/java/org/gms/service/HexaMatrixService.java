/*
 * HEXA 矩阵（6 转）服务端状态服务 —— TMS 282.3 → s9 移植。
 *
 * 来源（均已实读，行号级）：
 *   - evidence/tms282/Tms282HexaMatrixRequest.java:10-16：C→S 0x0490 的 265 布局：
 *     int type；0=activate(coreId)、1=enforce(coreId,levels,costs)、2=stat(coreId,3 stats)、
 *     3=(coreId,weight)、5=(coreId,preset)、7=(cost,i32 n,...)、8=(str)。
 *   - evidence/tms282/HexaSkill.java:14-140 / HexaStat.java:15-156：实体与 DB 列语义。
 *   - evidence/tms282/HexaMatrixConstants.java:24-34：属性核心 ID 50000000/1/2。
 *   - evidence/tms282/hexa-connect-skills.tsv(567 数据行)：coreId→connectSkill 映射。
 *   - VCoreService.java:52-437：s9 静态缓存 + DAO best-effort 风格（本类仿此）。
 *
 * 职责边界：满级 6 转技能由「快速转职.js:386-403 grantSixthJobSkills」changeSkillLevel=30
 * 已赋予；本服务只记录/维护 HEXA 核心配置状态（哪些 core 激活、等级、属性槽），
 * 不重复调用 Character.changeSkillLevel，避免双重赋值。
 *
 * HEXA 操作立即尝试保存；失败或保存期间的新改动由主存档继续重试。
 */
package org.gms.service;

import org.gms.client.inventory.HexaSkill;
import org.gms.client.inventory.HexaStat;
import org.gms.constants.HexaMatrixConstants;
import org.gms.dao.HexaDAO;
import org.gms.dao.HexaDAO.Snapshot;
import org.gms.service.persistence.HexaDataService;
import org.gms.util.I18nUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** HEXA 矩阵状态缓存 + 操作（静态工具类，无 Spring；仿 VCoreService.java:52）。 */
public final class HexaMatrixService {
    private static final Logger log = LoggerFactory.getLogger(HexaMatrixService.class);

    // ========================================================================
    // 操作结果码（与 HexaMatrixHandler 回包契约一致）
    // ========================================================================
    public static final int CODE_OK = 0;              // 成功
    public static final int CODE_NOT_FOUND = 1;       // core 未登记/参数不合法
    public static final int CODE_INVALID_STATE = 2;   // 状态不允许（如重复激活）
    public static final int CODE_NO_CONFIG = 6;       // core→connectSkill 映射不存在

    // ========================================================================
    // 只有技能和属性都读取成功才发布缓存。登录读取失败不允许用空白占位符覆盖旧数据。
    // ========================================================================
    private static final ConcurrentHashMap<Integer, Matrix> MATRICES = new ConcurrentHashMap<>();

    private static final class Matrix {
        private final int id;
        private volatile List<HexaSkill> skills;
        private volatile Map<Integer, HexaStat> stats;
        private Snapshot persisted;
        private Snapshot pending;

        Matrix(int id, Connection con) throws SQLException {
            this.id = id;
            skills = List.copyOf(HexaDAO.loadSkills(con, id));
            stats = Collections.unmodifiableMap(HexaDAO.loadStats(con, id));
            persisted = Snapshot.capture(id, skills, stats);
        }

        // 客户端处理和旧角色逻辑仍可直接更新元素。比较不可变行而非集合引用。
        synchronized boolean dirty() {
            return pending != null || !persisted.equals(Snapshot.capture(id, skills, stats));
        }

        synchronized void confirmed(Snapshot saved) {
            if (pending == saved) {
                persisted = saved;
                pending = null;
            }
        }
    }

    private HexaMatrixService() {
    }

    private static Matrix matrix(int id) {
        Matrix cached = MATRICES.get(id);
        if (cached != null) return cached;
        // 不在 ConcurrentHashMap 的分段锁内等待连接。跨表读取与独立更新按角色串行。
        try (var store = HexaDataService.open();
             var tx = new CharacterDataStore.SaveTransaction(store.connection())) {
            store.lockCharacter(id);
            cached = MATRICES.get(id);
            if (cached == null) {
                cached = new Matrix(id, store.connection());
                MATRICES.put(id, cached);
            }
            tx.commit();
            return cached;
        } catch (SQLException e) {
            log.warn(I18nUtil.getLogMessage("GameStore.failure"), "Hexa.load", e.getSQLState());
            return null;
        }
    }

    public static List<HexaSkill> getSkills(int characterId) {
        Matrix value = matrix(characterId);
        return value == null ? List.of() : value.skills;
    }

    public static Map<Integer, HexaStat> getStats(int characterId) {
        Matrix value = matrix(characterId);
        return value == null ? Map.of() : value.stats;
    }

    /** 碎片余额本版与旧实现一致，未启用增减。 */
    public static int getFragments(int characterId) {
        return 0;
    }

    public static void loadOnce(int characterId) {
        matrix(characterId);
    }

    public static void load(int characterId) {
        loadOnce(characterId);
    }

    // ========================================================================
    // 操作（C→S type 0/1/2/3/5/7/8；对应 Tms282HexaMatrixRequest.java:11-13）
    // ========================================================================

    /**
     * type 0 激活：coreId → connectSkill，记入 hexaskills（等级取满级 30）。
     * 满级技能实际等级由快速转职.js:386-403 已赋予，此处只落配置状态（职责边界）。
     *
     * @param coreId 核心 ID（100000xx 等，见 hexa-connect-skills.tsv:4）
     * @return CODE_OK / CODE_NO_CONFIG / CODE_INVALID_STATE
     */
    public static int activate(int characterId, int coreId) {
        int[] connect = HexaMatrixConstants.getConnectSkills(coreId);
        if (connect.length == 0) {
            log.warn("[HEXA] 激活失败：core 未登记 connectSkill cid={} coreId={}", characterId, coreId);
            return CODE_NO_CONFIG;
        }
        Matrix value = matrix(characterId);
        if (value == null) return CODE_INVALID_STATE;
        synchronized (value) {
            if (MATRICES.get(characterId) != value) return CODE_INVALID_STATE;
            List<HexaSkill> list = new ArrayList<>(value.skills);
            // 去重：同一 skillId 已激活则拒绝（TMS282 HexaSkill 每技能一行）。
            for (HexaSkill sk : list) {
                for (int skillId : connect) {
                    if (sk.getSkillId() == skillId) {
                        log.info("[HEXA] 重复激活 cid={} coreId={} skillId={}", characterId, coreId, skillId);
                        return CODE_INVALID_STATE;
                    }
                }
            }
            // 取主 connectSkill（列表第一个）落库；其余 connectSkill 为同 core 的辅助技能，
            // 其等级已由快速转职.js 赋予，不重复建行（避免 hexaskills 多行同 core 冲突）。
            HexaSkill sk = new HexaSkill(connect[0], HexaMatrixConstants.MAX_HEXA_LEVEL);
            sk.setCharId(characterId);
            list.add(sk);
            value.skills = List.copyOf(list);
        }
        touch(characterId);
        log.info("[HEXA] 激活成功 cid={} coreId={} skillId={} level={}",
                characterId, coreId, connect[0], HexaMatrixConstants.MAX_HEXA_LEVEL);
        return CODE_OK;
    }

    /**
     * type 1 强化：读 levels/costs 但本版不增益——满级 6 转技能等级已由快速转职.js 赋予 30，
     * HEXA 核心强化属于客户端展示层消耗（索尔艾尔达/碎片），服务端简化布局不承载该数值。
     * 仍回 CODE_OK 让客户端完成开窗/操作闭环（真机若需扣碎片，在此方法加 FRAGMENTS 增减）。
     */
    public static int enforce(int characterId, int coreId, int levels, int costs) {
        if (HexaMatrixConstants.getConnectSkills(coreId).length == 0 && !isStatCore(coreId)) {
            log.warn("[HEXA] 强化 core 未登记 cid={} coreId={}", characterId, coreId);
            return CODE_NO_CONFIG;
        }
        log.info("[HEXA] 强化（简化：等级已满，不增益）cid={} coreId={} levels={} costs={}",
                characterId, coreId, levels, costs);
        return CODE_OK;
    }

    /**
     * type 2 属性：把 coreId 对应 preset 的三属性槽写入 hexastats。
     * s1/s2/s3 为 statType（-1=空），等级本版取 0（简化布局只传类型，lead 拍板）。
     */
    public static int setStat(int characterId, int coreId, int s1, int s2, int s3) {
        if (!isStatCore(coreId)) {
            log.warn("[HEXA] 属性 core 非法 cid={} coreId={}（应为 50000000/1/2）", characterId, coreId);
            return CODE_NO_CONFIG;
        }
        int preset = HexaMatrixConstants.getStatPreset(coreId);
        Matrix value = matrix(characterId);
        if (value == null) return CODE_INVALID_STATE;
        synchronized (value) {
            if (MATRICES.get(characterId) != value) return CODE_INVALID_STATE;
            Map<Integer, HexaStat> map = new LinkedHashMap<>(value.stats);
            HexaStat st = new HexaStat(coreId, preset);
            st.setCharId(characterId);
            st.setStat(0, s1, 0);
            st.setStat(1, s2, 0);
            st.setStat(2, s3, 0);
            map.put(preset, st);
            value.stats = Collections.unmodifiableMap(map);
        }
        touch(characterId);
        log.info("[HEXA] 属性更新 cid={} coreId={} preset={} s1={} s2={} s3={}",
                characterId, coreId, preset, s1, s2, s3);
        return CODE_OK;
    }

    /** 属性核心 ID 判定（TMS282 HexaMatrixConstants.java:24-34）。 */
    private static boolean isStatCore(int coreId) {
        return coreId == HexaMatrixConstants.STAT_CORE_ID_0
                || coreId == HexaMatrixConstants.STAT_CORE_ID_1
                || coreId == HexaMatrixConstants.STAT_CORE_ID_2;
    }

    // ========================================================================
    // 落库 / 清理
    // ========================================================================

    /** 不在角色存档内触发懒加载。外层拥有事务，只在 commit 成功后执行返回的回执。 */
    public static Runnable saveToDb(Connection con, int characterId) throws SQLException {
        if (con.getAutoCommit()) throw new SQLException(null, "25000");
        Matrix value = MATRICES.get(characterId);
        if (value == null || !value.dirty()) return () -> {};
        var store = HexaDataService.using(con);
        store.lockCharacter(characterId);
        Snapshot next;
        synchronized (value) {
            if (MATRICES.get(characterId) != value) return () -> {};
            next = Snapshot.capture(characterId, value.skills, value.stats);
            if (value.pending == null && value.persisted.equals(next)) return () -> {};
            value.pending = next;
        }
        next.write(store);
        return () -> value.confirmed(next);
    }

    /** 保留激活和属性操作的即时落库。失败时仍有脏快照，角色存档会重试。 */
    public static void touch(int characterId) {
        Matrix value = MATRICES.get(characterId);
        if (value == null || !value.dirty()) return;
        try (var store = HexaDataService.open();
             var tx = new CharacterDataStore.SaveTransaction(store.connection())) {
            var saved = saveToDb(store.connection(), characterId);
            tx.commit();
            saved.run();
        } catch (SQLException e) {
            log.warn(I18nUtil.getLogMessage("GameStore.failure"), "Hexa.save", e.getSQLState());
        }
    }

    /** 掉线和测试清理只可移除已确认的版本。不能丢弃未确认或失败的写入。 */
    public static void clearCache(int characterId) {
        Matrix value = MATRICES.get(characterId);
        if (value == null) return;
        synchronized (value) {
            if (!value.dirty()) MATRICES.remove(characterId, value);
        }
    }
}
