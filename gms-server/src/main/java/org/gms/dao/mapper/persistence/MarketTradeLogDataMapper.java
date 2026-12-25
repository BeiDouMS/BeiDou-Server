package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface MarketTradeLogDataMapper {
    int recordInsertMarketTradeLog(@Param("value1") int value1, @Param("value2") long value2, @Param("value3") int value3, @Param("value4") String value4, @Param("value5") String value5, @Param("value6") int value6);
    List<StoreRow> statsSelectMarketTradeLog(@Param("itemid") int itemid);
    List<StoreRow> statsSelectMarketTradeLog2(@Param("itemid") int itemid);
}
