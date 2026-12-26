/*
 * HEXA 矩阵持久化（V1.11.38__hexa.sql）。读写只借用调用方连接。
 * 写入策略：按 charid 先删后插。两表自增 id 为本地标识，不依赖外部稳定 oid。
 */
package org.gms.dao;

import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.HexaDataService;

import org.gms.client.inventory.HexaSkill;
import org.gms.client.inventory.HexaStat;
import org.gms.service.persistence.HexaDataService.SaveSkillsInsertHexaskillsRow;
import org.gms.service.persistence.HexaDataService.SaveStatsInsertHexastatsRow;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class HexaDAO {
    private HexaDAO() {
    }

    /** 读取角色全部 HEXA 技能（hexaskills 表；TMS282 HexaSkill.java:22-45 等价）。 */
    public static List<HexaSkill> loadSkills(Connection con, int characterId) throws SQLException {
        List<HexaSkill> list = new ArrayList<>();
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
        return list;
    }

    /** 读取角色全部 HEXA 属性（hexastats 表；TMS282 HexaStat.java:23-53 等价）。 */
    public static Map<Integer, HexaStat> loadStats(Connection con, int characterId) throws SQLException {
        Map<Integer, HexaStat> map = new LinkedHashMap<>();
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
        return map;
    }

    /** 不保留可被游戏逻辑继续修改的 HexaSkill/HexaStat 引用。 */
    public record Snapshot(int characterId, List<SaveSkillsInsertHexaskillsRow> skills,
                           List<SaveStatsInsertHexastatsRow> stats) {
        public static Snapshot capture(int characterId, List<HexaSkill> skills, Map<Integer, HexaStat> stats) {
            var skillRows = skills.stream().map(sk -> new SaveSkillsInsertHexaskillsRow(characterId,
                    sk.getSkillId(), sk.getSkillLevel(), sk.isEnabled() ? 1 : 0, sk.isDisabled() ? 1 : 0)).toList();
            var statRows = stats.values().stream().map(st -> new SaveStatsInsertHexastatsRow(characterId,
                    st.getPreset(), st.getCoreId(), st.getStatByIndex(0), st.getLevelByIndex(0),
                    st.getStatByIndex(1), st.getLevelByIndex(1), st.getStatByIndex(2), st.getLevelByIndex(2))).toList();
            return new Snapshot(characterId, skillRows, statRows);
        }

        public void write(HexaDataService store) throws SQLException {
            store.saveSkillsDeleteHexaskills(characterId);
            store.saveSkillsInsertHexaskillsBatch(skills);
            store.saveStatsDeleteHexastats(characterId);
            store.saveStatsInsertHexastatsBatch(stats);
        }
    }
}
