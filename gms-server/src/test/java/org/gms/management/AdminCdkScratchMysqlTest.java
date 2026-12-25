package org.gms.management;

import com.mybatisflex.core.datasource.FlexDataSource;
import com.mybatisflex.spring.FlexSqlSessionFactoryBean;
import com.mybatisflex.spring.FlexTransactionManager;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.gms.dao.mapper.CdkAdminMapper;
import org.gms.dao.mapper.CommerceGameMapper;
import org.gms.dao.mapper.GiftBagAdminMapper;
import org.gms.exception.BizException;
import org.gms.management.CdkAdminService.BagQuery;
import org.gms.management.CdkAdminService.Create;
import org.gms.management.CdkAdminService.Search;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/** 仅接入独立的本机临时 MySQL，不加载应用配置、不启动游戏。 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class AdminCdkScratchMysqlTest {
    @Test void issueAndProtectRedeemedBatches() throws Exception {
        int port = Integer.parseInt(System.getenv("BD_SCRATCH_MYSQL_PORT"));
        assertTrue(port >= 1024 && port <= 65535 && port != 3306);
        String schema = "bd_cdk_test_" + UUID.randomUUID().toString().replace("-", "");
        String url = "jdbc:mysql://127.0.0.1:" + port + "/";
        var ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, "root", System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
        try (var root = ds.getConnection(); var statement = root.createStatement()) {
            statement.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            try {
                ds.setUrl(url + schema);
                var check = new JdbcTemplate(ds);
                assertEquals(schema, check.queryForObject("SELECT DATABASE()", String.class));
                try (var connection = ds.getConnection()) {
                    for (String file : List.of("V1.11.62__xy_cdk", "V1.11.64__sponsor_enhance",
                            "V1.12.107__cdk_create", "V1.12.107__cdk_create")) {
                        ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/" + file + ".sql"));
                    }
                }
                var factory = new FlexSqlSessionFactoryBean();
                factory.setDataSource(new FlexDataSource("cdk_scratch", ds, false));
                var session = new SqlSessionTemplate(Objects.requireNonNull(factory.getObject()));
                session.getConfiguration().addMapper(CdkAdminMapper.class);
                session.getConfiguration().addMapper(CommerceGameMapper.class);
                session.getConfiguration().addMapper(GiftBagAdminMapper.class);
                var game = session.getMapper(CommerceGameMapper.class);
                var tx = new FlexTransactionManager();
                var service = new CdkAdminService(session.getMapper(CdkAdminMapper.class), session.getMapper(GiftBagAdminMapper.class), tx);
                checkGeneration(check, service);
                checkBagAndConsumption(check, service, game, new TransactionTemplate(tx));
            } finally {
                statement.execute("DROP DATABASE " + schema);
            }
        }
    }

    private static Create form(String bag, String revision, int quantity) {
        return new Create("Fixture", 120, bag, revision, quantity, 2, null, null, "sample", "{}");
    }

    private static void checkGeneration(JdbcTemplate db, CdkAdminService service) throws Exception {
        String key = UUID.randomUUID().toString();
        var create = form("0", "", 1001);
        // 末步失败应撤销已经生成的两组卡和整个批次，不能留下空的占位请求。
        db.execute("CREATE TRIGGER fail_cdk BEFORE UPDATE ON bd_cdk_create FOR EACH ROW "
                + "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='SCRATCH_CDK_ABORT'");
        try {
            assertThrows(BizException.class, () -> service.create(1, "admin", key, create));
        } finally {
            db.execute("DROP TRIGGER fail_cdk");
        }
        for (String table : List.of("bd_cdk_create", "xy_cdk_batch", "xy_cdk_code")) {
            assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class));
        }
        var barrier = new CyclicBarrier(4);
        try (var pool = Executors.newFixedThreadPool(4)) {
            var tasks = IntStream.range(0, 4).mapToObj(n -> pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return service.create(1, "admin", key, create).id();
            })).toList();
            String first = tasks.getFirst().get(30, TimeUnit.SECONDS);
            for (var task : tasks) assertEquals(first, task.get(30, TimeUnit.SECONDS));
        }
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM xy_cdk_batch", Integer.class));
        assertEquals(1001, db.queryForObject("SELECT COUNT(DISTINCT code) FROM xy_cdk_code", Integer.class));
        assertThrows(BizException.class, () -> service.create(1, "admin", key, form("0", "", 1)));
        var list = service.list(new Search("ixt", 1, 20));
        assertEquals(1L, list.total());
        var row = list.rows().getFirst();
        assertEquals("admin", row.createBy());
        assertEquals(2, row.maxExchange());
        long batch = Long.parseLong(row.id());
        var last = service.codes(batch, 51, 20, false);
        assertEquals(1, last.rows().size());
        assertEquals(1001, service.codes(batch, 1, 0, true).rows().size());
        assertThrows(BizException.class, () -> service.remove(batch, ""));
        assertTrue(service.remove(batch, row.id()));
        assertThrows(BizException.class, () -> service.create(1, "admin", key, create));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM xy_cdk_code", Integer.class));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM bd_cdk_create", Integer.class));
    }

    private static void checkBagAndConsumption(JdbcTemplate db, CdkAdminService service, CommerceGameMapper game,
                                               TransactionTemplate tx) {
        db.update("""
                INSERT INTO xy_gift_bag(id,name,reward_json,create_time,update_time)
                VALUES (77,'Gift','{"nx":10}',NOW(),NOW())
                """);
        String key = UUID.randomUUID().toString();
        var selected = service.bags(new BagQuery("Gift")).getFirst();
        assertEquals("77", selected.id());
        db.update("UPDATE xy_gift_bag SET enabled=0 WHERE id=77");
        assertTrue(service.bags(new BagQuery("")).isEmpty());
        assertThrows(BizException.class, () -> service.create(2, "admin", key, form("77", selected.revision(), 3)));
        // 同一秒内只改奖励，其余可见元数据不变，旧页面核对的礼包必须失效。
        db.update("UPDATE xy_gift_bag SET enabled=1, reward_json=? WHERE id=77", "{\"nx\":11}");
        assertThrows(BizException.class, () -> service.create(2, "admin", key, form("77", selected.revision(), 3)));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM xy_cdk_batch WHERE gift_bag_id=77", Integer.class));
        var current = service.bags(new BagQuery("77")).getFirst();
        assertNotEquals(selected.revision(), current.revision());
        String id = service.create(2, "admin", key, form("77", current.revision(), 3)).id();
        long batch = Long.parseLong(id);
        var card = service.codes(batch, 1, 20, false).rows().getFirst();
        // 使用线上兑换同一套批次、卡号锁与扣次语句。多次卡首次兑换后仍为可兑换状态。
        tx.executeWithoutResult(status -> {
            assertNotNull(game.lockBatch(batch));
            var code = game.lockCode(card.code());
            assertEquals(1, game.takeCode(code.getId(), 1, "test", ""));
            assertEquals(1, game.takeBatch(batch));
            assertEquals(1, game.recordRedemption(code.getId(), 1, 1, 120, "{}"));
        });
        assertThrows(BizException.class, () -> service.remove(batch, id));
        db.update("UPDATE xy_cdk_batch SET used_count=0 WHERE id=?", batch);
        assertThrows(BizException.class, () -> service.remove(batch, id));
        db.update("UPDATE xy_cdk_code SET exchange_count=0,character_id=NULL,exchange_time=NULL WHERE batch_id=?", batch);
        assertThrows(BizException.class, () -> service.remove(batch, id));
        assertEquals(3, db.queryForObject("SELECT COUNT(*) FROM xy_cdk_code WHERE batch_id=?", Integer.class, batch));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM xy_cdk_exchange_log", Integer.class));
    }
}
