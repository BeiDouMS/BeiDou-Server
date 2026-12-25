package org.gms.management;

import com.mybatisflex.core.datasource.FlexDataSource;
import com.mybatisflex.spring.FlexSqlSessionFactoryBean;
import com.mybatisflex.spring.FlexTransactionManager;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.gms.dao.mapper.PlayerGrantMapper;
import org.gms.exception.BizException;
import org.gms.management.PlayerGrantService.Check;
import org.gms.management.PlayerGrantService.Form;
import org.gms.management.PlayerGrantService.Receipt;
import org.gms.model.dto.GiveResourceReqDTO;
import org.gms.service.GiveService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 使用独立的本机临时 MySQL 8 和真实 Flex 事务，游戏发放始终使用替身。 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class AdminGrantScratchMysqlTest {
    @Test void migrationReplayRaceAndManualChecks() throws Exception {
        String schema = "bd_grant_test_" + UUID.randomUUID().toString().replace("-", "");
        String url = "jdbc:mysql://127.0.0.1:" + System.getenv("BD_SCRATCH_MYSQL_PORT") + "/";
        var ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, "root", System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
        try (var root = ds.getConnection(); var sql = root.createStatement()) {
            sql.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            ds.setUrl(url + schema);
            try {
                verifyReceipts(ds);
            } finally {
                sql.execute("DROP DATABASE " + schema);
            }
        }
    }

    private void verifyReceipts(UnpooledDataSource ds) throws Exception {
        var migration = new ClassPathResource("db/migration/V1.12.106__player_grant.sql");
        try (var connection = ds.getConnection(); var sql = connection.createStatement()) {
            sql.execute("CREATE TABLE bd_admin_assignment(account_id INT, role_key VARCHAR(40), PRIMARY KEY(account_id,role_key))");
            sql.execute("INSERT INTO bd_admin_assignment VALUES(1,'root'),(2,'root'),(3,'support')");
            ScriptUtils.executeSqlScript(connection, migration);
        }
        var factory = new FlexSqlSessionFactoryBean();
        factory.setDataSource(new FlexDataSource("player_grant_scratch", ds, false));
        var sessions = new SqlSessionTemplate(Objects.requireNonNull(factory.getObject()));
        sessions.getConfiguration().addMapper(PlayerGrantMapper.class);
        var mapper = sessions.getMapper(PlayerGrantMapper.class);
        var give = mock(GiveService.class);
        var service = new PlayerGrantService(mapper, give, new FlexTransactionManager());
        assertNull(service.latest(1));
        assertThrows(BizException.class, () -> service.latest(3));
        assertThrows(BizException.class, () -> service.submit(3, id(), form("", 1)));
        verifyNoInteractions(give);

        String first = id();
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(invocation -> {
            started.countDown();
            assertTrue(release.await(10, TimeUnit.SECONDS));
            return null;
        }).when(give).give(any());
        try (var pool = Executors.newSingleThreadExecutor()) {
            var task = pool.submit(() -> service.submit(1, first, form("", 100)));
            try {
                assertTrue(started.await(10, TimeUnit.SECONDS));
                Receipt pending = service.latest(1);
                assertEquals("PROCESSING", pending.state());
                assertEquals(pending, service.submit(1, first, form("", 100)));
                assertThrows(BizException.class, () -> service.submit(1, id(), form(first, 1)));
                assertThrows(BizException.class, () -> service.check(1, new Check(first)));
                assertNull(service.latest(2));
            } finally {
                release.countDown();
            }
            Receipt accepted = task.get(10, TimeUnit.SECONDS);
            assertEquals("ACCEPTED", accepted.state());
            assertEquals(accepted, service.submit(1, first, form("", 100)));
            assertThrows(BizException.class, () -> service.submit(1, first, form("", 200)));
            assertThrows(BizException.class, () -> service.submit(1, first, form(first, 100)));
            assertThrows(BizException.class, () -> service.check(1, new Check(first)));
            assertThrows(BizException.class, () -> service.submit(1, id(), form("", 100)));
        }
        verify(give, times(1)).give(any());
        try (var connection = ds.getConnection()) {
            ScriptUtils.executeSqlScript(connection, migration);
        }
        assertEquals(first, service.latest(1).requestId());

        // 多个窗口的请求号不同，前驱相同。仅一个成功占位并调用发放服务。
        var barrier = new CyclicBarrier(8);
        try (var pool = Executors.newFixedThreadPool(8)) {
            var tasks = IntStream.range(1, 9).mapToObj(i -> pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                try {
                    return service.submit(1, id(), form(first, i));
                } catch (BizException denied) {
                    return null;
                }
            })).toList();
            int accepted = 0;
            for (var task : tasks) if (task.get(20, TimeUnit.SECONDS) != null) accepted++;
            assertEquals(1, accepted);
        }
        verify(give, times(2)).give(any());

        String previous = service.latest(1).requestId();
        String uncertain = id();
        doThrow(new IllegalStateException("private")).when(give).give(any());
        var unknown = service.submit(1, uncertain, form(previous, 1));
        assertEquals("UNKNOWN", unknown.state());
        assertEquals(unknown, service.submit(1, uncertain, form(previous, 1)));
        assertThrows(BizException.class, () -> service.submit(1, id(), form(uncertain, 1)));
        assertThrows(BizException.class, () -> service.check(2, new Check(uncertain)));
        assertEquals("CHECKED", service.check(1, new Check(uncertain)).state());
        assertThrows(BizException.class, () -> service.check(1, new Check(uncertain)));
        assertEquals("CHECKED", service.submit(1, uncertain, form(previous, 1)).state());
        verify(give, times(3)).give(any());
        try (var connection = ds.getConnection(); var stmt = connection.createStatement();
             var rows = stmt.executeQuery("SELECT failure_class FROM bd_player_grant WHERE state='CHECKED'")) {
            assertTrue(rows.next());
            assertEquals(IllegalStateException.class.getName(), rows.getString(1));
        }

        // 模拟占位后进程崩溃。重建服务仍只读已有回执，不锁定另一位管理员。
        String interrupted = id();
        doThrow(new AssertionError("crash")).when(give).give(any());
        assertThrows(AssertionError.class, () -> service.submit(1, interrupted, form(uncertain, 1)));
        var restarted = new PlayerGrantService(mapper, give, new FlexTransactionManager());
        assertEquals("PROCESSING", restarted.submit(1, interrupted, form(uncertain, 1)).state());
        assertThrows(BizException.class, () -> restarted.check(1, new Check(interrupted)));
        assertThrows(BizException.class, () -> restarted.submit(1, id(), form(interrupted, 1)));
        verify(give, times(4)).give(any());
        doNothing().when(give).give(any());
        assertEquals("ACCEPTED", restarted.submit(2, first, form("", 100)).state());
    }

    private static String id() {
        return UUID.randomUUID().toString();
    }

    private static Form form(String previous, int quantity) {
        var grant = new GiveResourceReqDTO();
        grant.setType((byte) 3);
        grant.setPlayerId(0);
        grant.setQuantity(quantity);
        return new Form(previous, grant);
    }
}
