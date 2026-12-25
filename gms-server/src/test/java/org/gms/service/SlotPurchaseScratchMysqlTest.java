package org.gms.service;

import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.gms.constants.id.ItemId;
import org.gms.dao.mapper.SlotPurchaseMapper.Card;
import org.gms.dao.mapper.SlotPurchaseMapper.Charge;
import org.gms.dao.mapper.SlotPurchaseMapper.Increase;
import org.gms.dao.mapper.SlotPurchaseMapper.Owner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.gms.service.SlotPurchaseStore.*;
import static org.gms.service.SlotPurchaseStore.Outcome.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.*;

/** 仅指定隔离 MySQL，使用随机库和合成角色，不经游戏启动流程。 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
@Timeout(60)
class SlotPurchaseScratchMysqlTest {
    private static final Owner PLAYER = new Owner(11, 101, 0, 3);
    private static final Increase ACCOUNT = new Increase(CHARACTER, 3, 1, 127);

    @Test
    void atomicDebitOwnershipRacesCardsAndLostAcknowledgement() throws Exception {
        String schema = "bd_slot_test_" + UUID.randomUUID().toString().replace("-", "");
        String rootUrl = "jdbc:mysql://127.0.0.1:" + System.getenv("BD_SCRATCH_MYSQL_PORT") + "/";
        var ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", rootUrl, "root",
                System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
        try (var root = ds.getConnection(); var sql = root.createStatement()) {
            sql.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            try {
                ds.setUrl(rootUrl + schema);
                prepare(ds);
                verifyMoneyAndCapacity(ds);
                verifyConcurrentPurchase(ds);
                verifyCards(ds);
                verifyLostReply(ds);
            } finally {
                sql.execute("DROP DATABASE " + schema);
            }
        }
    }

    private static void prepare(UnpooledDataSource ds) throws SQLException {
        try (var con = ds.getConnection(); var sql = con.createStatement()) {
            sql.execute("""
                    CREATE TABLE accounts (
                      id INT PRIMARY KEY, loggedin INT, characterslots INT,
                      nxCredit INT, maplePoint INT, nxPrepaid INT, mts_wallet_version BIGINT NOT NULL DEFAULT 0
                    ) ENGINE=InnoDB
                    """);
            sql.execute("""
                    CREATE TABLE characters (
                      id INT PRIMARY KEY, accountid INT, world INT,
                      equipslots INT DEFAULT 24, useslots INT DEFAULT 32,
                      setupslots INT DEFAULT 40, etcslots INT DEFAULT 48
                    ) ENGINE=InnoDB
                    """);
            sql.execute("""
                    CREATE TABLE storages (
                      accountid INT, world INT, slots INT, PRIMARY KEY(accountid,world)
                    ) ENGINE=InnoDB
                    """);
            sql.execute("""
                    CREATE TABLE inventoryitems (
                      characterid INT, type INT, inventorytype INT, position INT,
                      itemid INT, quantity INT, expiration BIGINT
                    ) ENGINE=InnoDB
                    """);
            sql.execute("INSERT INTO accounts VALUES (11,2,3,20000,5000,8000,0), (12,2,127,9000,0,0,0)");
            sql.execute("INSERT INTO characters(id, accountid, world) VALUES (101,11,0), (102,12,0)");
            sql.execute("INSERT INTO storages VALUES (11,0,40),(11,1,4)");
            sql.execute("""
                    INSERT INTO inventoryitems VALUES
                    (101,1,5,1,5432000,1,-1), (101,1,5,2,5430000,2,-1),
                    (101,1,5,3,5431000,1,-1), (102,1,5,1,5432000,1,-1)
                    """);
        }
    }

    private static void verifyMoneyAndCapacity(UnpooledDataSource ds) throws SQLException {
        Charge nx = new Charge(1, 20000, 4000);
        Increase equip = new Increase(1, 24, 4, 96);
        // 即使余额碰巧相同，MTS 钱包版本不一致也不得扣款。
        assertEquals(Outcome.REJECTED, transact(ds::getConnection,
                c -> pay(c, PLAYER, new Charge(4, 8000, 4000, 1), List.of(equip))));
        // 第一栏已写，第二栏原容量不同，整笔回滚。
        assertEquals(REJECTED, transact(ds::getConnection, c -> pay(c, PLAYER, nx,
                List.of(equip, new Increase(2, 30, 4, 96)))));
        assertEquals(24, read(ds, "SELECT equipslots FROM characters WHERE id=101"));
        assertEquals(REJECTED, transact(ds::getConnection, c -> pay(c,
                new Owner(11, 102, 0, 3), nx, List.of(ACCOUNT))));
        assertEquals(REJECTED, transact(ds::getConnection, c -> pay(c,
                new Owner(11, 101, 1, 3), nx, List.of(ACCOUNT))));
        assertEquals(REJECTED, transact(ds::getConnection, c -> pay(c, PLAYER,
                new Charge(1, 20001, 4000), List.of(ACCOUNT))));
        assertEquals(REJECTED, transact(ds::getConnection, c -> pay(c,
                new Owner(12, 102, 0, 127), new Charge(1, 9000, 4000),
                List.of(new Increase(0, 127, 1, 127)))));
        assertEquals(20000, read(ds, "SELECT nxCredit FROM accounts WHERE id=11"));
        assertEquals(9000, read(ds, "SELECT nxCredit FROM accounts WHERE id=12"));

        assertEquals(APPLIED, transact(ds::getConnection, c -> pay(c, PLAYER, new Charge(2, 5000, 5000),
                List.of(equip, new Increase(2, 32, 4, 96), new Increase(3, 40, 8, 96), new Increase(4, 48, 4, 96)))));
        assertEquals(0, read(ds, "SELECT maplePoint FROM accounts WHERE id=11"));
        assertEquals(1, read(ds, "SELECT COUNT(*) FROM characters WHERE id=101 AND equipslots=28 AND useslots=36 AND setupslots=48 AND etcslots=52"));
        assertEquals(APPLIED, transact(ds::getConnection, c -> pay(c, PLAYER, new Charge(4, 8000, 8000),
                List.of(new Increase(STORAGE, 40, 8, 48)))));
        assertEquals(0, read(ds, "SELECT nxPrepaid FROM accounts WHERE id=11"));
        assertEquals(48, read(ds, "SELECT slots FROM storages WHERE accountid=11 AND world=0"));
        assertEquals(4, read(ds, "SELECT slots FROM storages WHERE accountid=11 AND world=1"));
    }

    private static void verifyConcurrentPurchase(UnpooledDataSource ds) throws Exception {
        Charge nx = new Charge(1, 20000, 6900);
        CyclicBarrier barrier = new CyclicBarrier(2);
        Callable<Outcome> buy = () -> {
            barrier.await(5, TimeUnit.SECONDS);
            return transact(ds::getConnection, c -> pay(c, PLAYER, nx, List.of(ACCOUNT)));
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(buy);
            var b = pool.submit(buy);
            var outcomes = List.of(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS));
            assertTrue(outcomes.contains(APPLIED));
            assertTrue(outcomes.contains(REJECTED));
        }
        assertEquals(4, read(ds, "SELECT characterslots FROM accounts WHERE id=11"));
        assertEquals(13100, read(ds, "SELECT nxCredit FROM accounts WHERE id=11"));
        assertEquals(REJECTED, transact(ds::getConnection, c -> pay(c, PLAYER, nx, List.of(ACCOUNT))));
    }

    private static void verifyCards(UnpooledDataSource ds) throws SQLException {
        Owner owner = new Owner(11, 101, 0, 4);
        Card lifeB = new Card(1, ItemId.MAPLE_LIFE_B, 1, -1);
        assertEquals(REJECTED, transact(ds::getConnection, c -> {
            create(c);
            useCard(c, owner, lifeB, 103, false);
            throw new SQLException("injected before commit");
        }));
        assertEquals(0, read(ds, "SELECT COUNT(*) FROM characters WHERE id=103"));
        assertEquals(4, read(ds, "SELECT characterslots FROM accounts WHERE id=11"));
        assertEquals(1, read(ds, "SELECT quantity FROM inventoryitems WHERE characterid=101 AND position=1"));
        assertEquals(REJECTED, transact(ds::getConnection, c -> {
            create(c);
            useCard(c, owner, new Card(2, ItemId.MAPLE_LIFE_B, 1, -1), 103, false);
        }));
        assertEquals(APPLIED, transact(ds::getConnection, c -> {
            create(c);
            useCard(c, owner, lifeB, 103, false);
        }));
        assertEquals(1, read(ds, "SELECT COUNT(*) FROM characters WHERE id=103"));
        assertEquals(0, read(ds, "SELECT COUNT(*) FROM inventoryitems WHERE characterid=101 AND position=1"));
        assertEquals(1, read(ds, "SELECT quantity FROM inventoryitems WHERE characterid=102 AND position=1"));
        Owner five = new Owner(11, 101, 0, 5);
        Card coupon = new Card(2, EXTRA_SLOT, 2, -1);
        assertEquals(APPLIED, transact(ds::getConnection, c -> useCard(c, five, coupon, 0, false)));
        assertEquals(1, read(ds, "SELECT quantity FROM inventoryitems WHERE characterid=101 AND position=2"));
        assertEquals(REJECTED, transact(ds::getConnection, c -> useCard(c,
                new Owner(11, 101, 0, 6), coupon, 0, false)));
        assertEquals(6, read(ds, "SELECT characterslots FROM accounts WHERE id=11"));
        assertEquals(APPLIED, transact(ds::getConnection, c -> {
            try (var sql = c.createStatement()) {
                sql.execute("INSERT INTO characters(id, accountid, world) VALUES (104,11,0)");
            }
            useCard(c, new Owner(11, 101, 0, 6), new Card(3, LIFE_A, 1, -1), 104, true);
        }));
        assertEquals(6, read(ds, "SELECT characterslots FROM accounts WHERE id=11"));
    }

    private static void create(Connection con) throws SQLException {
        try (var sql = con.createStatement()) {
            sql.execute("INSERT INTO characters(id, accountid, world) VALUES (103,11,0)");
        }
    }

    private static void verifyLostReply(UnpooledDataSource ds) throws Exception {
        Owner owner = new Owner(11, 101, 0, 6);
        Write charge = c -> pay(c, owner, new Charge(1, 13100, 6900), List.of(new Increase(0, 6, 1, 127)));
        try (var real = ds.getConnection()) {
            var lost = mock(Connection.class, delegatesTo(real));
            doAnswer(invocation -> {
                real.commit();
                throw new SQLException("lost commit reply");
            }).when(lost).commit();
            assertEquals(UNKNOWN, transact(() -> lost, charge));
        }
        assertEquals(REJECTED, transact(ds::getConnection, charge));
        assertEquals(7, read(ds, "SELECT characterslots FROM accounts WHERE id=11"));
        assertEquals(6200, read(ds, "SELECT nxCredit FROM accounts WHERE id=11"));
    }

    private static int read(UnpooledDataSource ds, String query) throws SQLException {
        try (var con = ds.getConnection(); var sql = con.createStatement(); var result = sql.executeQuery(query)) {
            assertTrue(result.next());
            return result.getInt(1);
        }
    }
}
