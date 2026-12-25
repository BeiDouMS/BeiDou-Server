package org.gms.server.maps;

import io.netty.channel.nio.NioEventLoopGroup;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.extension.ExtendWith;

import java.net.InetSocketAddress;
import java.nio.channels.ServerSocketChannel;
import java.sql.Connection;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.gms.server.maps.Encrypted083PeerTest.connect;
import static org.junit.jupiter.api.Assertions.*;

/** 用真实行锁确认同步 JDBC 等待期间，同一个事件循环仍能处理另一条加密连接。 */
@ExtendWith(OfflineGameContext.class)
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_DATADIR", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class EncryptedIngressScratchMysqlTest {
    @Test @Timeout(45)
    void waitingOnAnInnoDbRowDoesNotBlockTheOtherSocket() throws Exception {
        var ds = MapleMapNetworkCombatTest.scratchDataSource();
        String schema = "bd_lock_" + UUID.randomUUID().toString().replace("-", "");
        try (var control = ds.getConnection(); var admin = control.createStatement()) {
            MapleMapNetworkCombatTest.verifyInstance(control);
            admin.execute("CREATE DATABASE " + schema);
            try (AutoCloseable cleanup = () -> admin.execute("DROP DATABASE " + schema);
                 var owner = MapleMapNetworkCombatTest.inCatalog(ds, schema);
                 var blocked = ds.getConnection(); var other = ds.getConnection();
                 var sql = owner.createStatement()) {
                sql.execute("CREATE TABLE slots (id INT PRIMARY KEY, revision INT NOT NULL) ENGINE=InnoDB");
                sql.executeUpdate("INSERT INTO slots VALUES (1,0),(2,0)");
                owner.setAutoCommit(false);
                sql.executeUpdate("UPDATE slots SET revision=10 WHERE id=1");
                exercise(control, owner, blocked, other);
                try (var result = sql.executeQuery("SELECT revision FROM slots ORDER BY id")) {
                    assertTrue(result.next());
                    assertEquals(2, result.getInt(1));
                    assertTrue(result.next());
                    assertEquals(1, result.getInt(1));
                }
            }
        }
    }

    private static void exercise(Connection control, Connection owner, Connection blocked, Connection other)
            throws Exception {
        long waitingId;
        try (var sql = blocked.createStatement(); var rows = sql.executeQuery("SELECT CONNECTION_ID()")) {
            assertTrue(rows.next());
            waitingId = rows.getLong(1);
        }
        var loop = new NioEventLoopGroup(1);
        try (var listener = ServerSocketChannel.open()) {
            listener.bind(new InetSocketAddress("127.0.0.1", 0));
            try (var a = connect(listener); var b = connect(listener);
                 var slow = new Encrypted083PeerTest.Link(loop, listener, a, () -> update(blocked, 1));
                 var fast = new Encrypted083PeerTest.Link(loop, listener, b, () -> update(other, 2))) {
                assertSame(slow.channel.eventLoop(), fast.channel.eventLoop());
                byte[] first = {1, 0}, next = {2, 0}, unrelated = {3, 0};
                try {
                    slow.wire.send(first);
                    slow.wire.send(next);
                    awaitRowLock(control, waitingId);
                    fast.wire.send(unrelated);
                    assertArrayEquals(unrelated, fast.wire.receive());
                    assertTrue(slow.received.isEmpty());
                    assertNull(fast.failure.get());
                } finally {
                    owner.rollback();
                }
                assertArrayEquals(first, slow.wire.receive());
                assertArrayEquals(next, slow.wire.receive());
                assertNull(slow.failure.get());
            }
        } finally {
            try {
                owner.rollback();
            } finally {
                loop.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
            }
        }
    }

    private static void update(Connection connection, int slot) throws Exception {
        try (var statement = connection.prepareStatement("UPDATE slots SET revision=revision+1 WHERE id=?")) {
            statement.setInt(1, slot);
            assertEquals(1, statement.executeUpdate());
        }
    }

    private static void awaitRowLock(Connection connection, long id) throws Exception {
        try (var query = connection.prepareStatement("""
                SELECT 1 FROM performance_schema.data_lock_waits w
                JOIN performance_schema.threads t ON t.thread_id=w.requesting_thread_id
                WHERE t.processlist_id=?
                """)) {
            query.setLong(1, id);
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            do {
                try (var rows = query.executeQuery()) {
                    if (rows.next()) return;
                }
                Thread.sleep(10);
            } while (System.nanoTime() < until);
            fail("No InnoDB lock wait observed");
        }
    }
}
