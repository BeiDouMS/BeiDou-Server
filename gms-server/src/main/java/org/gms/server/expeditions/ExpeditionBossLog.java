/*
    This file is part of the HeavenMS MapleStory Server
    Copyleft (L) 2016 - 2019 RonanLana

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
package org.gms.server.expeditions;

import org.gms.dao.JdbcStatements;
import org.gms.client.Character;
import org.gms.config.GameConfig;
import org.gms.util.I18nUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.util.DatabaseConnection;
import org.gms.util.Pair;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Calendar;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/**
 * @author Conrad
 * @author Ronan
 */
public class ExpeditionBossLog {

    private static final Logger LOGGER = LoggerFactory.getLogger(ExpeditionBossLog.class);

    public enum BossLogEntry {
        // 与 ExpeditionType 同名。未配置每日上限的新增战场默认不限。
        // 括号内为「默认次数」：0=不限；原 5 种沿用原值，新增 8 种默认不限
        BALROG_EASY(0, 1, false),
        BALROG_NORMAL(0, 1, false),
        SCARGA(1, 1, false),
        SHOWA(0, 1, false),
        ZAKUM(2, 1, false),
        HORNTAIL(2, 1, false),
        CHAOS_ZAKUM(0, 1, false),
        CHAOS_HORNTAIL(0, 1, false),
        ARIANT(0, 1, false),
        ARIANT1(0, 1, false),
        ARIANT2(0, 1, false),
        PINKBEAN(1, 1, false),
        CWKPQ(0, 1, false),
        SCARLION(2, 1, false), KREXEL(2, 1, false),  // 2026-12-08 新增：梦幻狮王/克雷塞尔远征，默认每日2次
        AKAYRUM(0, 1, false), VONBON(0, 1, false), PIERRE(0, 1, false),
        CQ(0, 1, false), VELLUM(0, 1, false),
        PAPULATUS(2, 1, false);  // PAPULATUS 原限制保留（虽不在 ExpeditionType 13 种内）

        private final int defaultEntries;
        private final int timeLength;
        private final int minChannel;
        private final int maxChannel;
        private final boolean week;

        BossLogEntry(int defaultEntries, int timeLength, boolean week) {
            this(defaultEntries, 0, Integer.MAX_VALUE, timeLength, week);
        }

        BossLogEntry(int defaultEntries, int minChannel, int maxChannel, int timeLength, boolean week) {
            this.defaultEntries = defaultEntries;
            this.minChannel = minChannel;
            this.maxChannel = maxChannel;
            this.timeLength = timeLength;
            this.week = week;
        }

        /** 实际次数：优先 game_config 的 expedition.daily_limit.<TYPE>（可热更），未配置用默认值；<=0=不限。 */
        public int entries() {
            // GameConfig.getValueProp 内部对 key 做 toLowerCase，配置 code 必须全小写才能命中
            String key = "expedition.daily_limit." + name().toLowerCase(Locale.ROOT);
            if (GameConfig.getValueProp("server", key) == null) return defaultEntries;
            return Math.max(0, GameConfig.getServerInt(key));
        }

        private static List<Pair<Timestamp, BossLogEntry>> getBossLogResetTimestamps(Calendar timeNow) {
            List<Pair<Timestamp, BossLogEntry>> resetTimestamps = new LinkedList<>();

            Timestamp ts = new Timestamp(timeNow.getTime().getTime());  // reset all table entries actually, thanks Conrad
            for (BossLogEntry b : BossLogEntry.values()) {
                resetTimestamps.add(new Pair<>(ts, b));
            }

            return resetTimestamps;
        }

        private static BossLogEntry getBossEntryByName(String name) {
            for (BossLogEntry b : BossLogEntry.values()) {
                if (name.contentEquals(b.name())) {
                    return b;
                }
            }

            return null;
        }

    }

    public static void resetBossLogTable() {
        /*
        Boss logs resets 12am, weekly thursday 12AM - thanks Smitty Werbenjagermanjensen (superadlez) - https://www.reddit.com/r/Maplestory/comments/61tiup/about_reset_time/
        */

        // 周/日清理统一：无条件删 attempttime < 本周期起点 的记录，保留当前周期内的记录
        ExpeditionBossLog.resetBossLogTable(true, getCycleBoundary(true));
        ExpeditionBossLog.resetBossLogTable(false, getCycleBoundary(false));
    }

    /**
     * 计算当前周期的起点时间戳（清理阈值）：
     * 日清理为今天0点，周清理为最近一个已过的周四0点（本周四未到则回退到上周四）。
     */
    static Calendar getCycleBoundary(boolean week) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (week) {
            c.set(Calendar.DAY_OF_WEEK, Calendar.THURSDAY);   // 本周四0点
            if (c.after(Calendar.getInstance())) {             // 本周四还没到，回退到上周四0点
                c.add(Calendar.DAY_OF_MONTH, -7);
            }
        }
        return c;
    }

    private static void resetBossLogTable(boolean week, Calendar c) {
        List<Pair<Timestamp, BossLogEntry>> resetTimestamps = BossLogEntry.getBossLogResetTimestamps(c);

        try (Connection con = DatabaseConnection.getConnection()) {
            for (Pair<Timestamp, BossLogEntry> p : resetTimestamps) {
                try (PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(ExpeditionBossLog.class, "resetBossLogTableDeleteFrom") + getBossLogTable(week) + JdbcStatements.sql(ExpeditionBossLog.class, "resetBossLogTableWhereAttempttimeAndBosstype"))) {
                    ps.setTimestamp(1, p.getLeft());
                    ps.setString(2, p.getRight().name());
                    ps.executeUpdate();
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    private static String getBossLogTable(boolean week) {
        return week ? JdbcStatements.sql(ExpeditionBossLog.class, "getBossLogTableBosslogWeekly") : JdbcStatements.sql(ExpeditionBossLog.class, "getBossLogTableBosslogDaily");
    }

    private static int countPlayerEntries(int cid, BossLogEntry boss) {
        int ret_count = 0;
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(ExpeditionBossLog.class, "countPlayerEntriesSelectCountFrom") + getBossLogTable(boss.week) + JdbcStatements.sql(ExpeditionBossLog.class, "countPlayerEntriesWhereCharacterid"))) {
            ps.setInt(1, cid);
            ps.setString(2, boss.name());
            ps.setTimestamp(3, new Timestamp(getCycleBoundary(boss.week).getTimeInMillis()));

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    ret_count = rs.getInt(1);
                } else {
                    ret_count = -1;
                }
            }
            return ret_count;
        } catch (SQLException e) {
            e.printStackTrace();
            return -1;
        }
    }

    private static void insertPlayerEntry(int cid, BossLogEntry boss) {
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(ExpeditionBossLog.class, "insertPlayerEntryInsertInto") + getBossLogTable(boss.week) + JdbcStatements.sql(ExpeditionBossLog.class, "insertPlayerEntryCharacteridBosstypeValues"))) {
            ps.setInt(1, cid);
            ps.setString(2, boss.name());
            ps.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    /** 注册只是预检。开战时核对全员，名单有人掉线、切线、离开招募图时不扣任何人的次数。 */
    static boolean admitBattle(Expedition expedition, String eventName, List<Character> team,
                               BooleanSupplier register) {
        ExpeditionType type = expedition.getType();
        if (!type.hasDedicatedBattle() || !(type.name() + "Battle").equals(eventName)) return false;
        var lobby = expedition.getRecruitingMap();
        if (lobby == null || lobby.getId() != type.getLobbyMap()) return false;
        var registered = expedition.getMembers().keySet();
        if (team.size() < type.getMinSize() || team.size() > type.getMaxSize()
                || team.size() != registered.size() || !team.contains(expedition.getLeader())) return false;
        for (Character member : team) {
            if (!registered.contains(member.getId()) || !member.isLoggedInWorld() || !member.isAlive()
                    || member.getMap() != lobby || member.getEventInstance() != null
                    || member.getLevel() < type.getMinLevel() || member.getLevel() > type.getMaxLevel()) return false;
            // 30027 开始时已发钥匙。任务记录永久有效，遗失道具不补发、不重复扣除。
            if (type != ExpeditionType.AKAYRUM) {
                byte status = member.getQuestStatus(30027);
                if (status != 1 && status != 2) return false;
            }
        }
        if (!GameConfig.getServerBoolean("use_enable_daily_expeditions")) return register.getAsBoolean();
        var boss = BossLogEntry.valueOf(type.name());
        // 各频道在同一 JVM。同一类型串行核验和写入，避免跨频道重复入场。
        synchronized (boss) {
            try (Connection con = DatabaseConnection.getConnection()) {
                return chargeParty(con, boss, registered.stream().sorted().toList(), boss.entries(), register);
            } catch (SQLException ex) {
                LOGGER.error(I18nUtil.getLogMessage("Expedition.admission.error", type.name(), ex.getMessage()), ex);
                return false;
            }
        }
    }

    /** 按远征原有零点日界记账。角色重连走 EIM.registerPlayer，不经过开战扣次。 */
    static boolean chargeParty(Connection con, BossLogEntry boss, List<Integer> ids, int limit,
                               BooleanSupplier register) throws SQLException {
        if (ids.isEmpty()) return false;
        Timestamp cutoff = new Timestamp(getCycleBoundary(false).getTimeInMillis());
        con.setAutoCommit(false);
        try {
            if (limit > 0) {
                try (var check = con.prepareStatement(JdbcStatements.sql(ExpeditionBossLog.class, "chargePartySelectBosslogDaily"))) {
                    check.setString(2, boss.name());
                    check.setTimestamp(3, cutoff);
                    for (int id : ids) {
                        check.setInt(1, id);
                        try (var rows = check.executeQuery()) {
                            if (!rows.next() || rows.getInt(1) >= limit) {
                                con.rollback();
                                return false;
                            }
                        }
                    }
                }
            }
            try (var add = con.prepareStatement(JdbcStatements.sql(ExpeditionBossLog.class, "chargePartyInsertBosslogDaily"))) {
                add.setString(2, boss.name());
                for (int id : ids) {
                    add.setInt(1, id);
                    if (add.executeUpdate() != 1) throw new SQLException("bosslog_daily");
                }
            }
            // 预写次数与实际传送共用一份快照。0 人、部分传送和注册报错都回滚整批。
            if (!register.getAsBoolean()) {
                con.rollback();
                return false;
            }
            con.commit();
            return true;
        } catch (SQLException | RuntimeException ex) {
            con.rollback();
            throw ex;
        }
    }

    public static boolean attemptBoss(int cid, int channel, Expedition exped, boolean log) {
        if (!GameConfig.getServerBoolean("use_enable_daily_expeditions")) {
            return true;
        }

        BossLogEntry boss = BossLogEntry.getBossEntryByName(exped.getType().name());
        if (boss == null) {
            return true;
        }

        if (channel < boss.minChannel || channel > boss.maxChannel) {
            return false;
        }

        int limit = boss.entries();
        if (limit > 0) {
            int used = countPlayerEntries(cid, boss);
            if (used < 0 || used >= limit) return false;
        }

        if (log) {
            insertPlayerEntry(cid, boss);
        }
        return true;
    }
}
