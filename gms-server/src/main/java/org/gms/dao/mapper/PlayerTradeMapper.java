package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Param;

/** 交易双方的流水必须作为同一条写入成功或失败。 */
public interface PlayerTradeMapper {
    record Entry(int fromId, int toId, long meso, long fee, String items, int mapId) {}

    int insertPair(@Param("first") Entry first, @Param("second") Entry second);
}
