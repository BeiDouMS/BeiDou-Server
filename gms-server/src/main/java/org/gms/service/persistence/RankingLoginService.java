package org.gms.service.persistence;

import org.apache.ibatis.exceptions.PersistenceException;
import org.gms.dao.mapper.RankingLoginMapper;
import org.gms.dao.mapper.RankingLoginMapper.Change;
import org.gms.dao.mapper.RankingLoginMapper.Row;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** 一次排序同时计算总榜和职业榜。旧任务借用同一事务连接，每 256 个变化写一次。 */
@Service
public class RankingLoginService extends MapperService<RankingLoginMapper> {
    private static final int BATCH_SIZE = 256;

    @Autowired
    public RankingLoginService(RankingLoginMapper mapper) {
        super(RankingLoginMapper.class, mapper);
    }

    private RankingLoginService(Connection connection) {
        super(RankingLoginMapper.class, connection, false);
    }

    public static RankingLoginService using(Connection connection) {
        return new RankingLoginService(connection);
    }

    @Transactional(rollbackFor = Exception.class)
    public void refresh(int worlds, int maxJob, long previousUpdate, boolean reset) throws SQLException {
        if (reset) mapped(RankingLoginMapper::reset);
        for (int world = 0; world < worlds; world++) {
            var standings = new Standings(world, maxJob, previousUpdate);
            mapped(mapper -> {
                mapper.world(standings.world, context -> standings.accept(context.getResultObject()));
                return null;
            });
            standings.flush();
        }
    }

    private final class Standings {
        private final int world;
        private final int[] groups;
        private final long previousUpdate;
        private final List<Change> pending = new ArrayList<>(BATCH_SIZE);
        private int rank;

        private Standings(int world, int maxJob, long previousUpdate) {
            this.world = world;
            this.groups = new int[maxJob + 1];
            this.previousUpdate = previousUpdate;
        }

        private void accept(Row row) {
            Integer group = row.jobGroup();
            boolean inGroup = group != null && group >= 0 && group < groups.length;
            int jobRank = inGroup ? ++groups[group] : 0;
            rank++;
            boolean carry = row.lastLogin() == null || row.lastLogin().getTime() < previousUpdate || row.loggedIn() > 0;
            int move = (carry ? row.rankMove() : 0) + row.overallRank() - rank;
            int jobMove = (carry ? row.jobRankMove() : 0) + row.jobRank() - jobRank;
            if (row.overallRank() == rank && row.rankMove() == move
                    && (!inGroup || row.jobRank() == jobRank && row.jobRankMove() == jobMove)) return;
            pending.add(new Change(row.id(), world, rank, move, inGroup, jobRank, jobMove));
            if (pending.size() == BATCH_SIZE) {
                try {
                    flush();
                } catch (SQLException failure) {
                    // ResultHandler 不允许抛出受检异常，保留 JDBC 异常链供外层事务回滚。
                    throw new PersistenceException(failure);
                }
            }
        }

        private void flush() throws SQLException {
            if (pending.isEmpty()) return;
            batch(pending, RankingLoginMapper::update);
            pending.clear();
        }
    }
}
