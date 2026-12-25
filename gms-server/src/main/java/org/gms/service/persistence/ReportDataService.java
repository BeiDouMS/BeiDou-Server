package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import org.gms.dao.mapper.persistence.ReportDataMapper;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class ReportDataService extends MapperService<ReportDataMapper> {
    @Autowired
    public ReportDataService(ReportDataMapper mapper) {
        super(ReportDataMapper.class, mapper);
    }

    private ReportDataService(Connection connection, boolean owned) {
        super(ReportDataMapper.class, connection, owned);
    }

    public static ReportDataService open() throws SQLException {
        return new ReportDataService(DatabaseConnection.getConnection(), true);
    }

    public int addReportInsertReports(Timestamp reporttime, int reporterid, int victimid, int reason, String chatlog, String description) throws SQLException {
        return mapped(m -> m.addReportInsertReports(reporttime, reporterid, victimid, reason, chatlog, description));
    }
}
