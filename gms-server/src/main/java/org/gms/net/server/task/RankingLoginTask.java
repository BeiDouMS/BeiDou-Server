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
import org.gms.service.persistence.RankingLoginService;
import org.gms.util.DatabaseConnection;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * @author Matze
 * @author Quit
 * @author Ronan
 */
public class RankingLoginTask implements Runnable {
    private long lastUpdate = System.currentTimeMillis();

    /** 重置与所有世界的读、写共用任务自建连接。任意一批失败，整轮回滚。 */
    static void refresh(Connection con, int worlds, int maxJob, long previousUpdate, boolean reset) throws SQLException {
        if (!con.getAutoCommit()) throw new SQLException();
        con.setAutoCommit(false);
        try {
            RankingLoginService.using(con).refresh(worlds, maxJob, previousUpdate, reset);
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
