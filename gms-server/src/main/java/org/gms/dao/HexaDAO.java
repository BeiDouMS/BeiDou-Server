/*
 * HEXA 矩阵持久化 DAO（s9 本地；V1.11.33__hexa.sql 两表）。
 *
 * 设计：静态原生 JDBC（镜像 VCoreDAO.java:24-178 的静态工具风格），不引入 Spring bean。
 * 写入策略：按 characterid 先删后插（同 VCoreDAO.saveCores:79-107），因为 HexaSkill/HexaStat
 * 的 id 为本地自增，不依赖外部稳定 oid。
 *
 * 门禁17（只落文件不执行 DDL）：V1.11.33__hexa.sql 只生成文件、不连库执行。
 * 因此本 DAO 所有方法 best-effort：表不存在 / 连接异常时 WARN 降级并返回空集合或静默失败，
 * 绝不抛出到登录/存盘主链路（与 VCoreDAO.loadAll:144-156 的 catch 语义一致）。
 *
 * 安全：所有 SQL 用 ? 占位符；只操作 hexaskills / hexastats 两张 HEXA 表。
 */
package org.gms.dao;

import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.HexaDataService;

import org.gms.client.inventory.HexaSkill;
import org.gms.client.inventory.HexaStat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class HexaDAO {
    private static final Logger log = LoggerFactory.getLogger(HexaDAO.class);

    private HexaDAO() {
    }

    /** 读取角色全部 HEXA 技能（hexaskills 表；TMS282 HexaSkill.java:22-45 等价）。 */
    public static List<HexaSkill> loadSkills(Connection con, int characterId) throws Exception {
        List<HexaSkill> list = new ArrayList<>();
        {
            {
                for (StoreRow rs : HexaDataService.using(con).loadSkillsSelectHexaskills(characterId)) {
                    HexaSkill sk = new HexaSkill();
                    sk.setId(rs.getInt("id"));                    // TMS282 HexaSkill.java:32
                    sk.setCharId(rs.getInt("charid"));            // :33
                    sk.setSkillId(rs.getInt("skillid"));          // :34
                    sk.setSkillLevel(rs.getInt("slv"));           // :35
                    sk.setEnabled(rs.getInt("enabled") != 0);     // :36
                    sk.setDisabled(rs.getInt("disabled") != 0);   // :37
                    list.add(sk);
                }
            }
        }
        return list;
    }

    /** 读取角色全部 HEXA 属性（hexastats 表；TMS282 HexaStat.java:23-53 等价）。 */
    public static Map<Integer, HexaStat> loadStats(Connection con, int characterId) throws Exception {
        Map<Integer, HexaStat> map = new LinkedHashMap<>();
        {
            {
                for (StoreRow rs : HexaDataService.using(con).loadStatsSelectHexastats(characterId)) {
                    HexaStat st = new HexaStat();
                    st.setId(rs.getInt("id"));                     // TMS282 HexaStat.java:33
                    st.setCharId(rs.getInt("charid"));             // :34
                    st.setPreset(rs.getInt("index"));              // :35
                    st.setCoreId(rs.getInt("coreid"));             // :36
                    st.setStat(0, rs.getInt("stat0"), rs.getInt("level0")); // :37-38, :43
                    st.setStat(1, rs.getInt("stat1"), rs.getInt("level1")); // :39-40, :44
                    st.setStat(2, rs.getInt("stat2"), rs.getInt("level2")); // :41-42, :45
                    map.put(st.getPreset(), st);                    // :46
                }
            }
        }
        return map;
    }

    /** 覆盖写入角色全部技能（先删后插，单 connection；调用方控制事务）。 */
    public static void saveSkills(Connection con, int characterId, List<HexaSkill> skills) throws Exception {
        HexaDataService.using(con).saveSkillsDeleteHexaskills(characterId);
        if (skills == null || skills.isEmpty()) {
            return;
        }
        {
            var pending = new ArrayList<HexaDataService.SaveSkillsInsertHexaskillsRow>();
            for (HexaSkill sk : skills) {
                pending.add(new HexaDataService.SaveSkillsInsertHexaskillsRow(characterId, sk.getSkillId(), sk.getSkillLevel(), sk.isEnabled() ? 1 : 0, sk.isDisabled() ? 1 : 0));
            }
            HexaDataService.using(con).saveSkillsInsertHexaskillsBatch(pending);
        }
    }

    /** 覆盖写入角色全部属性（先删后插；stat/level 三槽对齐 TMS282 HexaStat.saveToSQL:55-94）。 */
    public static void saveStats(Connection con, int characterId, Map<Integer, HexaStat> stats) throws Exception {
        HexaDataService.using(con).saveStatsDeleteHexastats(characterId);
        if (stats == null || stats.isEmpty()) {
            return;
        }
        {
            var pending = new ArrayList<HexaDataService.SaveStatsInsertHexastatsRow>();
            for (HexaStat st : stats.values()) {
                pending.add(new HexaDataService.SaveStatsInsertHexastatsRow(characterId, st.getPreset(), st.getCoreId(), st.getStatByIndex(0), st.getLevelByIndex(0), st.getStatByIndex(1), st.getLevelByIndex(1), st.getStatByIndex(2), st.getLevelByIndex(2)));
            }
            HexaDataService.using(con).saveStatsInsertHexastatsBatch(pending);
        }
    }

    /** 一次性加载某人全部 HEXA 数据（best-effort；表未建时 WARN 降级，填充空集合）。 */
    public static void loadAll(int characterId,
                               java.util.function.Consumer<List<HexaSkill>> skillsSetter,
                               java.util.function.Consumer<Map<Integer, HexaStat>> statsSetter) {
        try (var store = HexaDataService.open()) {
            skillsSetter.accept(loadSkills(store.connection(), characterId));
            statsSetter.accept(loadStats(store.connection(), characterId));
        } catch (Exception e) {
            // 门禁17：表未建/连接失败只告警，不崩登录（V1.11.33__hexa.sql 尚未由用户执行）。
            log.warn("[HEXA] 载入失败（表可能未建）cid={}: {}", characterId, e.getMessage());
            skillsSetter.accept(new ArrayList<>());
            statsSetter.accept(new LinkedHashMap<>());
        }
    }

    /** 一次性保存某人全部 HEXA 数据（单事务；best-effort，失败 WARN 不崩存盘）。 */
    public static void saveAll(int characterId, List<HexaSkill> skills, Map<Integer, HexaStat> stats) {
        try (var store = HexaDataService.open()) {
            boolean oldAuto = store.connection().getAutoCommit();
            store.connection().setAutoCommit(false);
            try {
                saveSkills(store.connection(), characterId, skills);
                saveStats(store.connection(), characterId, stats);
                store.connection().commit();
            } catch (Exception e) {
                store.connection().rollback();
                throw e;
            } finally {
                store.connection().setAutoCommit(oldAuto);
            }
        } catch (Exception e) {
            log.warn("[HEXA] 保存失败（表可能未建）cid={}: {}", characterId, e.getMessage());
        }
    }
}
