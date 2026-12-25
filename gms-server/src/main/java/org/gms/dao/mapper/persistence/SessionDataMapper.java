package org.gms.dao.mapper.persistence;

import java.sql.Timestamp;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface SessionDataMapper {
    int deleteExpiredHwidAccountsDeleteHwidaccounts();
    List<StoreRow> getHwidsForAccountSelectHwidaccounts(@Param("accountid") int accountid);
    int registerAccountAccessInsertHwidaccounts(@Param("accountid") int accountid, @Param("hwid") String hwid, @Param("expiresat") Timestamp expiresat);
    List<StoreRow> getHwidRelevanceSelectHwidaccounts(@Param("accountid") int accountid);
    int updateAccountAccessUpdateHwidaccounts(@Param("relevance") int relevance, @Param("expiresat") Timestamp expiresat, @Param("accountid") int accountid, @Param("hwid") String hwid);
}
