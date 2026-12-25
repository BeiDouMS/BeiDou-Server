package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.PmobRemoveDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class PmobRemoveDataService extends MapperService<PmobRemoveDataMapper> {
    @Autowired
    public PmobRemoveDataService(PmobRemoveDataMapper mapper) {
        super(PmobRemoveDataMapper.class, mapper);
    }

    private PmobRemoveDataService(Connection connection, boolean owned) {
        super(PmobRemoveDataMapper.class, connection, owned);
    }

    public static PmobRemoveDataService open() throws SQLException {
        return new PmobRemoveDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> lockSpawns(int world, int map, String type, int life, int x1, int x2, int y1, int y2) throws SQLException {
        return mapped(m -> m.lockSpawns(world, map, type, life, x1, x2, y1, y2));
    }

    public int deleteSpawns(int world, int map, String type, int life, int x1, int x2, int y1, int y2) throws SQLException {
        return mapped(m -> m.deleteSpawns(world, map, type, life, x1, x2, y1, y2));
    }

    @org.springframework.transaction.annotation.Transactional(rollbackFor = SQLException.class)
    public List<StoreRow> removeSpawns(int world, int map, String type, int life, int x, int y) throws SQLException {
        if (!ownsConnection()) return removeLocked(world, map, type, life, x, y);
        var con = connection();
        con.setAutoCommit(false);
        try {
            var matches = removeLocked(world, map, type, life, x, y);
            con.commit();
            return matches;
        } catch (SQLException | RuntimeException | Error failure) {
            con.rollback();
            throw failure;
        }
    }

    private List<StoreRow> removeLocked(int world, int map, String type, int life, int x, int y) throws SQLException {
        var matches = lockSpawns(world, map, type, life, x - 50, x + 50, y - 50, y + 50);
        if (deleteSpawns(world, map, type, life, x - 50, x + 50, y - 50, y + 50) != matches.size()) {
            throw new SQLException("plife", "40001");
        }
        return matches;
    }
}
