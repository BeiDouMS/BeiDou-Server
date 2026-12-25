package org.gms.dao.mapper;

import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.gms.service.persistence.RankingLoginService;
import org.gms.service.persistence.UnBanService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 只在专属临时库内构造排名与封禁样本，无真实账号。 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_DATADIR", matches = ".+")
class RankingUnBanScratchMysqlTest {
    @Test void sortedGroupsAndOwnerOnlyUnbanAreAtomic() throws Exception {
        int port = Integer.parseInt(System.getenv("BD_SCRATCH_MYSQL_PORT"));
        assertTrue(port >= 1024 && port <= 65535 && port != 3306 && port != 33060);
        var data = Path.of(System.getenv("BD_SCRATCH_MYSQL_DATADIR")).toRealPath();
        var base = "jdbc:mysql://127.0.0.1:" + port + "/";
        var options = "?connectTimeout=5000&socketTimeout=15000&rewriteBatchedStatements=true";
        var ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", base + options, "root",
                System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
        String schema = "bd_rank_" + UUID.randomUUID().toString().replace("-", "");
        try (var control = ds.getConnection(); var admin = control.createStatement()) {
            try (var rows = admin.executeQuery("SELECT @@datadir,@@port,@@bind_address,VERSION()")) {
                assertTrue(rows.next());
                assertTrue(Files.isSameFile(data, Path.of(rows.getString(1))));
                assertEquals(port, rows.getInt(2));
                assertEquals("127.0.0.1", rows.getString(3));
                assertTrue(rows.getString(4).startsWith("8."));
            }
            admin.execute("CREATE DATABASE " + schema);
            ds.setUrl(base + schema + options);
            try (AutoCloseable cleanup = () -> admin.execute("DROP DATABASE " + schema);
                 var con = ds.getConnection(); var sql = con.createStatement()) {
                assertEquals(schema, con.getCatalog());
                sql.execute("CREATE TABLE accounts (id INT PRIMARY KEY,banned INT,tempban BIGINT,lastlogin DATETIME,loggedin INT)");
                sql.execute("INSERT INTO accounts VALUES (1,1,777,NULL,0),(2,1,888,NOW(),1)");
                sql.execute("""
                        CREATE TABLE characters(id INT PRIMARY KEY, name VARCHAR(30), accountid INT, world INT,
                            gm INT, job INT, level INT DEFAULT 70, exp INT DEFAULT 1, lastExpGainTime INT DEFAULT 0,
                            fame INT DEFAULT 0, meso INT DEFAULT 0, `rank` INT DEFAULT 0, rankMove INT DEFAULT 7,
                            jobRank INT DEFAULT 9, jobRankMove INT DEFAULT 8,
                            CONSTRAINT late_failure CHECK (id <> 258 OR `rank` = 0))
                        """);
                try (var insert = con.prepareStatement(
                        "INSERT INTO characters(id,name,accountid,world,gm,job) VALUES (?,?,?,?,?,?)")) {
                    for (int i = 1; i <= 259; i++) {
                        insert.setInt(1, i);
                        insert.setString(2, i == 1 ? "demo'name" : "p" + i);
                        insert.setInt(3, i);
                        insert.setInt(4, i <= 257 ? 0 : 1);
                        insert.setInt(5, i == 259 ? 2 : 0);
                        if (i == 2) insert.setNull(6, java.sql.Types.INTEGER);
                        else insert.setInt(6, i == 3 ? 2500 : 100);
                        insert.addBatch();
                    }
                    insert.executeBatch();
                }
                var ranking = RankingLoginService.using(con);
                con.setAutoCommit(false);
                assertThrows(SQLException.class, () -> ranking.refresh(2, 22, 0, true));
                con.rollback();
                assertEquals(259, scalar(con, "SELECT COUNT(*) FROM characters WHERE `rank` = 0 AND rankMove = 7"));
                sql.execute("ALTER TABLE characters DROP CHECK late_failure");
                ranking.refresh(2, 22, 0, true);
                con.commit();
                assertEquals(257, scalar(con, "SELECT COUNT(*) FROM characters WHERE world=0 AND id=`rank` AND rankMove=-id"));
                assertEquals(2, scalar(con, "SELECT COUNT(*) FROM characters WHERE id IN (2,3) AND jobRank=9 AND jobRankMove=0"));
                assertEquals(255, scalar(con, "SELECT jobRank FROM characters WHERE id=257"));
                assertEquals(1, scalar(con, "SELECT `rank` FROM characters WHERE id=258"));
                assertEquals(0, scalar(con, "SELECT `rank` FROM characters WHERE id=259"));
                sql.execute("CREATE TABLE ipbans(aid INT)");
                sql.execute("INSERT INTO ipbans VALUES (1),(2)");
                con.commit();
                var bans = UnBanService.using(con);
                // 缺失最后一张表，先前两次写入均须可回滚。
                assertThrows(SQLException.class, () -> bans.clearBan("demo'name"));
                con.rollback();
                assertEquals(2, scalar(con, "SELECT SUM(banned) FROM accounts"));
                assertEquals(2, scalar(con, "SELECT COUNT(*) FROM ipbans"));
                sql.execute("CREATE TABLE macbans(aid INT)");
                sql.execute("INSERT INTO macbans VALUES (1),(2)");
                con.commit();
                assertThrows(SQLException.class, () -> bans.clearBan("unknown"));
                con.rollback();
                bans.clearBan("demo'name");
                con.commit();
                assertEquals(777, scalar(con, "SELECT tempban FROM accounts WHERE id=1 AND banned=0"));
                assertEquals(888, scalar(con, "SELECT tempban FROM accounts WHERE id=2 AND banned=1"));
                assertEquals(2, scalar(con, "SELECT SUM(aid) FROM ipbans"));
                assertEquals(2, scalar(con, "SELECT SUM(aid) FROM macbans"));
            }
        }
    }

    private static int scalar(Connection con, String sql) throws SQLException {
        try (var statement = con.createStatement(); var rows = statement.executeQuery(sql)) {
            assertTrue(rows.next());
            return rows.getInt(1);
        }
    }
}
