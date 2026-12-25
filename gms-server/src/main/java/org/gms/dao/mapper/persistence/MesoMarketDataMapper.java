package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.GeneratedId;
import org.gms.dao.model.StoreRow;

@Mapper
public interface MesoMarketDataMapper {
    List<StoreRow> lockMatch(@Param("worldId") int worldId, @Param("buying") boolean buying, @Param("userId") int userId, @Param("price") long price);
    List<StoreRow> listBook(@Param("worldId") int worldId, @Param("buy") boolean buy, @Param("depth") int depth);
    int markClaimed(@Param("characterId") int characterId, @Param("meso") boolean meso, @Param("points") boolean points);
    List<StoreRow> countToday(@Param("userId") int userId);
    List<StoreRow> countOpen(@Param("userId") int userId);
    int insertOrder(@Param("worldId") int worldId, @Param("userId") int userId, @Param("characterId") int characterId, @Param("isBuy") boolean isBuy, @Param("price") long price, @Param("count") long count, @Param("escrowMeso") long escrowMeso, @Param("generated") GeneratedId generated);
    List<StoreRow> selectLock(@Param("id") long id);
    int updateSeller(@Param("value1") long value1, @Param("value2") long value2, @Param("value3") long value3, @Param("value4") long value4, @Param("id") long id);
    int updateBuyer(@Param("value1") long value1, @Param("value2") long value2, @Param("id") long id);
    int insertTrade(@Param("worldId") int worldId, @Param("buyOrderId") long buyOrderId, @Param("sellOrderId") long sellOrderId, @Param("price") long price, @Param("count") long count, @Param("grossMeso") long grossMeso, @Param("taxMeso") long taxMeso);
    int updateCancel(@Param("id") long id);
    List<StoreRow> selectPending(@Param("characterId") int characterId);
    int updateRestore(@Param("value1") long value1, @Param("value2") long value2, @Param("value3") long value3, @Param("id") long id);
    List<StoreRow> selectOrders(@Param("characterId") int characterId);
    List<StoreRow> selectLastPrice(@Param("worldId") int worldId);
}
