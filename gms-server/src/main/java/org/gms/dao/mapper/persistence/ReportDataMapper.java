package org.gms.dao.mapper.persistence;

import java.sql.Timestamp;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ReportDataMapper {
    int addReportInsertReports(@Param("reporttime") Timestamp reporttime, @Param("reporterid") int reporterid, @Param("victimid") int victimid, @Param("reason") int reason, @Param("chatlog") String chatlog, @Param("description") String description);
}
