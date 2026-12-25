package org.gms.dao.mapper.persistence;

import java.sql.Timestamp;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface ExpeditionBossLogDataMapper {
    int resetEntries(@Param("cutoff") Timestamp cutoff, @Param("type") String type, @Param("weekly") boolean weekly);
    List<StoreRow> countEntries(@Param("cid") int cid, @Param("type") String type, @Param("cutoff") Timestamp cutoff, @Param("weekly") boolean weekly);
    int insertEntry(@Param("cid") int cid, @Param("type") String type, @Param("weekly") boolean weekly);
    List<StoreRow> chargePartySelectBosslogDaily(@Param("characterid") int characterid, @Param("bosstype") String bosstype, @Param("attempttime") Timestamp attempttime);
    int chargePartyInsertBosslogDaily(@Param("characterid") int characterid, @Param("bosstype") String bosstype);
}
