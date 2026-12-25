package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import org.gms.dao.mapper.persistence.ExpLoggerDataMapper;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class ExpLoggerDataService extends MapperService<ExpLoggerDataMapper> {
    @Autowired
    public ExpLoggerDataService(ExpLoggerDataMapper mapper) {
        super(ExpLoggerDataMapper.class, mapper);
    }

    private ExpLoggerDataService(Connection connection, boolean owned) {
        super(ExpLoggerDataMapper.class, connection, owned);
    }

    public static ExpLoggerDataService open() throws SQLException {
        return new ExpLoggerDataService(DatabaseConnection.getConnection(), true);
    }

    public int psInsertCharacterexplogs(float worldExpRate, int expCoupon, long gainedExp, long currentExp, Timestamp expGainTime, int charid) throws SQLException {
        return mapped(m -> m.psInsertCharacterexplogs(worldExpRate, expCoupon, gainedExp, currentExp, expGainTime, charid));
    }

    public record PsInsertCharacterexplogsRow(float worldExpRate, int expCoupon, long gainedExp, long currentExp, Timestamp expGainTime, int charid) {}

    public void psInsertCharacterexplogsBatch(List<PsInsertCharacterexplogsRow> rows) throws SQLException {
        batch(rows, (m, row) -> m.psInsertCharacterexplogs(row.worldExpRate(), row.expCoupon(), row.gainedExp(), row.currentExp(), row.expGainTime(), row.charid()));
    }
}
