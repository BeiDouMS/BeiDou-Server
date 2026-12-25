package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.session.ResultHandler;

import java.sql.Timestamp;

@Mapper
public interface RankingLoginMapper {
    record Row(int id, Integer jobGroup, int overallRank, int rankMove, int jobRank, int jobRankMove,
               Timestamp lastLogin, int loggedIn) {}

    record Change(int id, int world, int rank, int move, boolean rankedJob, int jobRank, int jobMove) {}

    int reset();
    void world(@Param("world") int world, ResultHandler<Row> visitor);
    int update(@Param("row") Change row);
}
