package org.gms.service;

import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.gms.dao.mapper.MtsPurchaseMapper.Offer;
import org.gms.service.MtsPurchaseStore.Order;
import org.gms.service.MtsPurchaseStore.View;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.gms.service.MtsPurchaseStore.Status.*;
import static org.gms.service.MtsPurchaseStore.settle;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.*;

/** 只连接门禁指定的回环测试实例，建随机库，运行正式映射和迁移。 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
@Timeout(75)
class MtsPurchaseScratchMysqlTest {
    private static final View BUYER = new View(101, 5_000, 0);
    private static final Offer OFFER = new Offer(71, 202, 2000000, 2, 1_001);
    private static final Order DIRECT = new Order(11, BUYER, 22, null, OFFER, false);
    private static final Order CART = new Order(11, BUYER, 22, null, OFFER, true);

    @Test
    void pricesLocksOwnershipReceiptsAndStaleSaves() throws Exception {
        String schema = "bd_mts_test_" + UUID.randomUUID().toString().replace("-", "");
        String url = "jdbc:mysql://127.0.0.1:" + System.getenv("BD_SCRATCH_MYSQL_PORT") + "/";
        var db = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, "root", System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
        try (var root = db.getConnection(); var sql = root.createStatement()) {
            sql.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            try {
                db.setUrl(url + schema);
                prepare(db);
                staleInputs(db);
                rolledBack(db);
                fromCart(db);
                competingBuyers(db);
                lostCommit(db, true);
                lostCommit(db, false);
            } finally {
                sql.execute("DROP DATABASE " + schema);
            }
        }
    }

    private static void prepare(UnpooledDataSource db) throws SQLException {
        execute(db, """
                CREATE TABLE accounts (id INT PRIMARY KEY, loggedin INT, nxPrepaid INT, nxCredit INT, maplePoint INT)
                ENGINE=InnoDB""",
                "CREATE TABLE characters (id INT PRIMARY KEY, accountid INT) ENGINE=InnoDB",
                "INSERT INTO accounts VALUES (11,2,5000,5,6),(22,0,90,7,8),(33,2,5000,9,10)",
                "INSERT INTO characters VALUES (101,11),(202,22),(203,22),(303,33)");
        try (var con = db.getConnection()) {
            ScriptUtils.executeSqlScript(con, new ClassPathResource("db/migration/V1.0.24__create_mts.sql"));
            var migration = new ClassPathResource("db/migration/V1.12.112__mts_settlement.sql");
            ScriptUtils.executeSqlScript(con, migration);
            ScriptUtils.executeSqlScript(con, migration);
        }
        reset(db);
    }

    private static void reset(UnpooledDataSource db) throws SQLException {
        execute(db, "DELETE FROM mts_purchase_receipt", "DELETE FROM mts_items", "DELETE FROM mts_cart",
                "UPDATE accounts SET loggedin=IF(id=22,0,2), nxPrepaid=IF(id=22,90,5000), mts_wallet_version=0",
                """
                INSERT INTO mts_items(id,tab,type,itemid,quantity,seller,price,sellername,sell_ends,giftFrom)
                VALUES (71,1,2,2000000,2,202,1001,'seller','2099-12-31','')""",
                "INSERT INTO mts_cart (itemid,cid) VALUES (71,101),(71,303)");
    }

    private static void staleInputs(UnpooledDataSource db) throws SQLException {
        for (var order : new Order[]{
                new Order(11, BUYER, 22, null, new Offer(71, 203, 2000000, 2, 1001), false),
                new Order(11, BUYER, 22, null, new Offer(71, 202, 2000000, 2, 1000), false),
                new Order(11, BUYER, 22, null, new Offer(71, 202, 2000000, 1, 1001), false),
                new Order(11, new View(303, 5000, 0), 22, null, OFFER, false),
                new Order(11, new View(101, 5000, 1), 22, null, OFFER, false),
                new Order(11, new View(101, 5001, 0), 22, null, OFFER, false),
                new Order(11, BUYER, 33, null, OFFER, false)}) {
            assertEquals(REJECTED, settle(db::getConnection, order, () -> true).status());
        }
        execute(db, "DELETE FROM mts_cart WHERE cid=101");
        assertEquals(REJECTED, settle(db::getConnection, CART, () -> true).status());
        assertEquals(0, read(db, "SELECT transfer FROM mts_items"));
        execute(db, "UPDATE mts_items SET sell_ends='2000-01-01'");
        assertEquals(REJECTED, settle(db::getConnection, DIRECT, () -> true).status());
        execute(db, "UPDATE mts_items SET sell_ends='2099-12-31', expiration=1");
        assertEquals(REJECTED, settle(db::getConnection, DIRECT, () -> true).status());
        execute(db, "UPDATE mts_items SET expiration=-1", "UPDATE accounts SET nxPrepaid=1200 WHERE id=11");
        assertEquals(REJECTED, settle(db::getConnection,
                new Order(11, new View(101, 1200, 0), 22, null, OFFER, false), () -> true).status());
        execute(db, "UPDATE accounts SET nxPrepaid=5000 WHERE id=11", "UPDATE accounts SET nxPrepaid=2147483647 WHERE id=22");
        assertEquals(REJECTED, settle(db::getConnection, DIRECT, () -> true).status());
        assertEquals(0, read(db, "SELECT COUNT(*) FROM mts_purchase_receipt"));
        assertEquals(0, read(db, "SELECT transfer FROM mts_items"));
    }

    private static void rolledBack(UnpooledDataSource db) throws SQLException {
        reset(db);
        // 两边更新与回执已执行，最终会话检查失效。
        assertEquals(REJECTED, settle(db::getConnection, DIRECT, () -> false).status());
        untouched(db);
        execute(db, """
                CREATE TRIGGER break_receipt BEFORE INSERT ON mts_purchase_receipt
                FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='forced receipt failure'""");
        assertEquals(REJECTED, settle(db::getConnection, DIRECT, () -> true).status());
        untouched(db);
        execute(db, "DROP TRIGGER break_receipt");
    }

    private static void untouched(UnpooledDataSource db) throws SQLException {
        assertEquals(0, read(db, "SELECT SUM(mts_wallet_version) FROM accounts"));
        assertEquals(5000, read(db, "SELECT nxPrepaid FROM accounts WHERE id=11"));
        assertEquals(90, read(db, "SELECT nxPrepaid FROM accounts WHERE id=22"));
        assertEquals(202, read(db, "SELECT seller FROM mts_items WHERE transfer=0"));
        assertEquals(2, read(db, "SELECT COUNT(*) FROM mts_cart"));
        assertEquals(0, read(db, "SELECT COUNT(*) FROM mts_purchase_receipt"));
    }

    private static void fromCart(UnpooledDataSource db) throws SQLException {
        execute(db, "UPDATE accounts SET loggedin=2 WHERE id=22");
        assertEquals(REJECTED, settle(db::getConnection, CART, () -> true).status());
        Order sale = new Order(11, BUYER, 22, new View(203, 90, 0), OFFER, true);
        var result = settle(db::getConnection, sale, () -> true);
        assertEquals(COMMITTED, result.status());
        assertEquals(1201, result.receipt().cost());
        assertEquals(3799, read(db, "SELECT nxPrepaid FROM accounts WHERE id=11"));
        assertEquals(1091, read(db, "SELECT nxPrepaid FROM accounts WHERE id=22"));
        assertEquals(101, read(db, "SELECT seller FROM mts_items WHERE transfer=1"));
        assertEquals(1, read(db, "SELECT from_cart FROM mts_purchase_receipt"));
        assertEquals(0, read(db, "SELECT COUNT(*) FROM mts_cart"));
        assertEquals(16, read(db, "SELECT SUM(maplePoint) FROM accounts WHERE id IN (11,33)"));
        assertEquals(REJECTED, settle(db::getConnection, sale, () -> true).status());
        try (var con = db.getConnection()) {
            con.setAutoCommit(false);
            assertThrows(SQLException.class, () -> MtsPurchaseService.checkSaveVersion(con, 22, 0));
            MtsPurchaseService.checkSaveVersion(con, 22, 1);
            con.rollback();
        }
    }

    private static void competingBuyers(UnpooledDataSource db) throws Exception {
        reset(db);
        var barrier = new CyclicBarrier(2);
        var rival = new Order(33, new View(303, 5000, 0), 22, null, OFFER, true);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> direct = () -> {
                barrier.await(10, TimeUnit.SECONDS);
                return settle(db::getConnection, DIRECT, () -> true).status() == COMMITTED;
            };
            var first = pool.submit(direct);
            var second = pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return settle(db::getConnection, rival, () -> true).status() == COMMITTED;
            });
            assertNotEquals(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));
        }
        assertEquals(1, read(db, "SELECT COUNT(*) FROM mts_purchase_receipt"));
        assertEquals(8799, read(db, "SELECT SUM(nxPrepaid) FROM accounts WHERE id IN (11,33)"));
        assertEquals(1091, read(db, "SELECT nxPrepaid FROM accounts WHERE id=22"));
        assertEquals(2, read(db, "SELECT SUM(mts_wallet_version) FROM accounts"));
        assertEquals(1, read(db, "SELECT COUNT(*) FROM mts_items m JOIN mts_purchase_receipt r ON r.listing_id=m.id AND r.buyer_character=m.seller WHERE m.transfer=1"));
        // 另一买家拿到账户新快照也不能买到已移交的挂单。
        var other = read(db, "SELECT buyer_account FROM mts_purchase_receipt") == 11 ? rival : DIRECT;
        assertEquals(REJECTED, settle(db::getConnection, other, () -> true).status());
    }

    private static void lostCommit(UnpooledDataSource db, boolean confirm) throws SQLException {
        reset(db);
        var opens = new AtomicInteger();
        var result = settle(() -> {
            if (opens.getAndIncrement() > 0) {
                if (!confirm) throw new SQLException("receipt unavailable");
                return db.getConnection();
            }
            var real = db.getConnection();
            var proxy = mock(Connection.class, delegatesTo(real));
            doAnswer(call -> {
                real.commit();
                throw new SQLException("lost acknowledgement");
            }).when(proxy).commit();
            return proxy;
        }, DIRECT, () -> true);
        assertEquals(confirm ? COMMITTED : UNKNOWN, result.status());
        assertEquals(2, opens.get());
        assertEquals(REJECTED, settle(db::getConnection, DIRECT, () -> true).status());
        assertEquals(1, read(db, "SELECT COUNT(*) FROM mts_purchase_receipt"));
        assertEquals(3799, read(db, "SELECT nxPrepaid FROM accounts WHERE id=11"));
        assertEquals(1091, read(db, "SELECT nxPrepaid FROM accounts WHERE id=22"));
    }

    private static void execute(UnpooledDataSource db, String... statements) throws SQLException {
        try (var con = db.getConnection(); var sql = con.createStatement()) {
            for (String statement : statements) sql.execute(statement);
        }
    }

    private static int read(UnpooledDataSource db, String query) throws SQLException {
        try (var con = db.getConnection(); var sql = con.createStatement(); var result = sql.executeQuery(query)) {
            assertTrue(result.next(), query);
            return result.getInt(1);
        }
    }
}
