/*
	This file is part of the OdinMS Maple Story Server
    Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
		       Matthias Butz <matze@odinms.de>
		       Jan Christian Meyer <vimes@odinms.de>

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as
    published by the Free Software Foundation version 3 as published by
    the Free Software Foundation. You may not use, modify or distribute
    this program under any other version of the GNU Affero General Public
    License.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/
package org.gms.net.server.task;

import org.gms.client.Job;
import org.gms.config.GameConfig;
import org.gms.net.server.Server;
import org.gms.dao.JdbcStatements;
import org.gms.util.DatabaseConnection;

import java.sql.*;

/**
 * @author Matze
 * @author Quit
 * @author Ronan
 */
public class RankingLoginTask implements Runnable {
    private static final int BATCH_SIZE = 256;
    private long lastUpdate = System.currentTimeMillis();

    private static void flush(PreparedStatement update, int expected) throws SQLException {
        if (expected == 0) return;
        int[] counts = update.executeBatch();
        if (counts.length != expected) throw new SQLException();
        for (int count : counts) {
            if (count == Statement.EXECUTE_FAILED) throw new SQLException();
        }
        update.clearBatch();
    }

    // 总榜和职业榜使用同一排序，单次遍历同时计算。超出已有职业组范围的角色仍只更新总榜。
    private static void rankWorld(PreparedStatement select, PreparedStatement update, int world,
                                  int maxJob, long previousUpdate) throws SQLException {
        select.setInt(1, world);
        int rank = 0;
        int[] groups = new int[maxJob + 1];
        int pending = 0;
        try (ResultSet rs = select.executeQuery()) {
            while (rs.next()) {
                int group = rs.getInt("jobGroup");
                boolean inGroup = !rs.wasNull() && group >= 0 && group <= maxJob;
                int jobRank = inGroup ? ++groups[group] : 0;
                rank++;
                Timestamp lastLogin = rs.getTimestamp("lastlogin");
                boolean carry = lastLogin == null || lastLogin.getTime() < previousUpdate || rs.getInt("loggedin") > 0;
                int oldRank = rs.getInt("overallRank");
                int oldMove = rs.getInt("rankMove");
                int oldJobRank = rs.getInt("jobRank");
                int oldJobMove = rs.getInt("jobRankMove");
                int move = (carry ? oldMove : 0) + oldRank - rank;
                int jobMove = (carry ? oldJobMove : 0) + oldJobRank - jobRank;
                if (oldRank == rank && oldMove == move && (!inGroup || oldJobRank == jobRank && oldJobMove == jobMove)) {
                    continue;
                }
                update.setInt(1, rank);
                update.setInt(2, move);
                update.setBoolean(3, inGroup);
                update.setInt(4, jobRank);
                update.setBoolean(5, inGroup);
                update.setInt(6, jobMove);
                update.setInt(7, rs.getInt("id"));
                update.setInt(8, world);
                update.addBatch();
                if (++pending == BATCH_SIZE) {
                    flush(update, pending);
                    pending = 0;
                }
            }
        }
        flush(update, pending);
    }

    /** 重置与所有世界的读、写共用任务自建连接。任意一批失败，整轮回滚。 */
    static void refresh(Connection con, int worlds, int maxJob, long previousUpdate, boolean reset) throws SQLException {
        if (!con.getAutoCommit()) throw new SQLException();
        con.setAutoCommit(false);
        try {
            if (reset) {
                try (var clear = con.prepareStatement(JdbcStatements.sql(RankingLoginTask.class, "reset"))) {
                    clear.executeUpdate();
                }
            }
            try (var select = con.prepareStatement(JdbcStatements.sql(RankingLoginTask.class, "world"));
                 var update = con.prepareStatement(JdbcStatements.sql(RankingLoginTask.class, "update"))) {
                for (int world = 0; world < worlds; world++) {
                    rankWorld(select, update, world, maxJob, previousUpdate);
                }
            }
            con.commit();
        } catch (SQLException | RuntimeException | Error failure) {
            try {
                con.rollback();
                con.setAutoCommit(true);
            } catch (SQLException rollback) {
                failure.addSuppressed(rollback);
            }
            throw failure;
        }
        con.setAutoCommit(true);
    }

    @Override
    public synchronized void run() {
        try (Connection con = DatabaseConnection.getConnection()) {
            refresh(con, Server.getInstance().getWorldsSize(), Job.getMax(), lastUpdate,
                    GameConfig.getServerBoolean("use_refresh_rank_move"));
            lastUpdate = System.currentTimeMillis();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }
}
