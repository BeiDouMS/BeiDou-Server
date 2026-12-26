package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.HexaDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class HexaDataService extends MapperService<HexaDataMapper> {
    @Autowired
    public HexaDataService(HexaDataMapper mapper) {
        super(HexaDataMapper.class, mapper);
    }

    private HexaDataService(Connection connection, boolean owned) {
        super(HexaDataMapper.class, connection, owned);
    }

    public static HexaDataService open() throws SQLException {
        return new HexaDataService(DatabaseConnection.getConnection(), true);
    }

    public static HexaDataService using(Connection connection) {
        return new HexaDataService(connection, false);
    }

    public void lockCharacter(int charid) throws SQLException {
        Integer locked = mapped(m -> m.lockCharacter(charid));
        if (locked == null || locked != charid) throw new SQLException(null, "02000");
    }

    public List<StoreRow> loadSkillsSelectHexaskills(int charid) throws SQLException {
        return mapped(m -> m.loadSkillsSelectHexaskills(charid));
    }

    public List<StoreRow> loadStatsSelectHexastats(int charid) throws SQLException {
        return mapped(m -> m.loadStatsSelectHexastats(charid));
    }

    public int saveSkillsDeleteHexaskills(int charid) throws SQLException {
        return mapped(m -> m.saveSkillsDeleteHexaskills(charid));
    }

    public int saveSkillsInsertHexaskills(int charid, int skillid, int slv, int enabled, int disabled) throws SQLException {
        return mapped(m -> m.saveSkillsInsertHexaskills(charid, skillid, slv, enabled, disabled));
    }

    public int saveStatsDeleteHexastats(int charid) throws SQLException {
        return mapped(m -> m.saveStatsDeleteHexastats(charid));
    }

    public int saveStatsInsertHexastats(int charid, int index, int coreid, int stat0, int level0, int stat1, int level1, int stat2, int level2) throws SQLException {
        return mapped(m -> m.saveStatsInsertHexastats(charid, index, coreid, stat0, level0, stat1, level1, stat2, level2));
    }

    public record SaveSkillsInsertHexaskillsRow(int charid, int skillid, int slv, int enabled, int disabled) {}

    public void saveSkillsInsertHexaskillsBatch(List<SaveSkillsInsertHexaskillsRow> rows) throws SQLException {
        batch(rows, (m, row) -> m.saveSkillsInsertHexaskills(row.charid(), row.skillid(), row.slv(), row.enabled(), row.disabled()));
    }

    public record SaveStatsInsertHexastatsRow(int charid, int index, int coreid, int stat0, int level0, int stat1, int level1, int stat2, int level2) {}

    public void saveStatsInsertHexastatsBatch(List<SaveStatsInsertHexastatsRow> rows) throws SQLException {
        batch(rows, (m, row) -> m.saveStatsInsertHexastats(row.charid(), row.index(), row.coreid(), row.stat0(), row.level0(), row.stat1(), row.level1(), row.stat2(), row.level2()));
    }
}
