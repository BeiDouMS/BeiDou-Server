package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** 交易双方的流水必须作为同一条写入成功或失败。 */
public interface PlayerTradeMapper {
    record Entry(int fromId, int toId, long meso, long fee, String items, int mapId) {}

    @Select("SELECT meso FROM characters WHERE id = #{id} AND accountid = #{account} FOR UPDATE")
    Long lockWallet(@Param("id") int id, @Param("account") int account);

    @Update("UPDATE characters SET meso = #{balance} WHERE id = #{id} AND accountid = #{account}")
    int saveWallet(@Param("id") int id, @Param("account") int account, @Param("balance") long balance);

    int insertPair(@Param("first") Entry first, @Param("second") Entry second);
}
