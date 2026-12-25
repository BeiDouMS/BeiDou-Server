package org.gms.client;

import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** 只在指定的本机隔离 MySQL 中使用临时库和合成账号。 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class InitialLoginScratchMysqlTest {
    @Test void changesBetweenCheckAndClaimFailClosed() throws Exception {
        String schema = "bd_login_test_" + UUID.randomUUID().toString().replace("-", "");
        String url = "jdbc:mysql://127.0.0.1:" + System.getenv("BD_SCRATCH_MYSQL_PORT") + "/";
        var ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, "root", System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
        try (var root = ds.getConnection(); var sql = root.createStatement()) {
            sql.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            ds.setUrl(url + schema);
            try {
                verifyLogins(ds);
            } finally {
                sql.execute("DROP DATABASE " + schema);
            }
        }
    }

    private void verifyLogins(UnpooledDataSource ds) throws Exception {
        try (var con = ds.getConnection(); var sql = con.createStatement()) {
            sql.execute("""
                    CREATE TABLE accounts (
                      id INT PRIMARY KEY, name VARCHAR(20), password VARCHAR(128), gender INT, banned INT,
                      pin VARCHAR(4), pic VARCHAR(6), characterslots INT, tos INT, language INT, loggedin INT,
                      lastlogin DATETIME, birthday DATE, tempban DATETIME
                    ) ENGINE=InnoDB
                    """);
            sql.execute("INSERT INTO accounts VALUES(41,'demo','sample',1,0,NULL,NULL,3,0,3,0,NULL,'2000-05-11',NULL)");
            var first = read(con);
            sql.execute("UPDATE accounts SET password = 'Sample'");
            assertNull(first.migrate(con, 41, "upgrade"));
            assertFalse(first.acceptTerms(con, 41));
            assertFalse(first.claim(con, 41, System.currentTimeMillis()));
            var verified = read(con);
            sql.execute("UPDATE accounts SET banned = 1");
            assertFalse(verified.claim(con, 41, System.currentTimeMillis()));
            assertNull(verified.migrate(con, 41, "upgrade"));
            sql.execute("UPDATE accounts SET banned = 0, tempban = NOW() + INTERVAL 1 HOUR");
            assertFalse(verified.claim(con, 41, System.currentTimeMillis()));
            sql.execute("UPDATE accounts SET tempban = NULL, pin = '0123'");
            assertFalse(verified.claim(con, 41, System.currentTimeMillis()));
            sql.execute("UPDATE accounts SET loggedin = 1");
            assertFalse(read(con).claim(con, 41, System.currentTimeMillis()));
            sql.execute("UPDATE accounts SET loggedin = 0");
            var beforeMigration = read(con);
            var migrated = beforeMigration.migrate(con, 41, "upgrade");
            assertNotNull(migrated);
            assertFalse(beforeMigration.claim(con, 41, System.currentTimeMillis()));
            assertTrue(migrated.acceptTerms(con, 41));
            assertFalse(migrated.acceptTerms(con, 41));
            var barrier = new CyclicBarrier(2);
            Callable<Boolean> attempt = () -> {
                try (var client = ds.getConnection()) {
                    barrier.await(10, TimeUnit.SECONDS);
                    return migrated.claim(client, 41, System.currentTimeMillis());
                }
            };
            try (var pool = Executors.newFixedThreadPool(2)) {
                var left = pool.submit(attempt);
                var right = pool.submit(attempt);
                assertNotEquals(left.get(15, TimeUnit.SECONDS), right.get(15, TimeUnit.SECONDS));
            }
            sql.execute("DELETE FROM accounts");
            assertFalse(migrated.claim(con, 41, System.currentTimeMillis()));
        }
    }

    private static InitialLogin read(Connection con) throws SQLException {
        try (var ps = con.prepareStatement(InitialLogin.LOOKUP)) {
            ps.setString(1, "demo");
            try (var rs = ps.executeQuery()) {
                assertTrue(rs.next());
                return new InitialLogin(rs.getInt("id"), rs.getString("password"), rs.getString("profile_version"));
            }
        }
    }
}
