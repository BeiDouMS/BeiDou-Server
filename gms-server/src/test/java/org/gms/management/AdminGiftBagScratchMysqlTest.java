package org.gms.management;

import com.mybatisflex.core.datasource.FlexDataSource;
import com.mybatisflex.spring.FlexSqlSessionFactoryBean;
import com.mybatisflex.spring.FlexTransactionManager;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.gms.dao.mapper.GiftBagAdminMapper;
import org.gms.dao.mapper.GiftBagAdminMapper.Bag;
import org.gms.exception.BizException;
import org.gms.management.GiftBagAdminService.Form;
import org.gms.management.GiftBagAdminService.Switch;
import org.gms.management.GiftBagAdminService.Target;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** 仅针对本机独立临时 MySQL，不接游戏服或业务库。 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class AdminGiftBagScratchMysqlTest {
    private static final String REWARD = "{ \"nx\": 8 }";

    @Test void duplicateNamesConcurrentBindingStaleEditAndProductReferences() throws Exception {
        String schema = "bd_bag_test_" + UUID.randomUUID().toString().replace("-", "");
        String url = "jdbc:mysql://127.0.0.1:" + System.getenv("BD_SCRATCH_MYSQL_PORT") + "/";
        var ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, "root", System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
        try (var root = ds.getConnection(); var sql = root.createStatement()) {
            sql.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            ds.setUrl(url + schema);
            try {
                verifyBags(ds, setup(ds));
            } finally {
                sql.execute("DROP DATABASE " + schema);
            }
        }
    }

    private GiftBagAdminService setup(UnpooledDataSource ds) throws Exception {
        try (var connection = ds.getConnection(); var sql = connection.createStatement()) {
            for (String script : List.of("V1.11.62__xy_cdk.sql", "V1.11.64__sponsor_enhance.sql",
                    "V1.12.103__portal_commerce.sql", "V1.12.108__asset_reference_indexes.sql",
                    "V1.12.108__asset_reference_indexes.sql")) {
                ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/" + script));
            }
            try (var keys = sql.executeQuery("""
                    SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics
                     WHERE table_schema=DATABASE() AND index_name IN
                       ('idx_bd_exchange_code_result','idx_bd_batch_bag','idx_bd_product_bag_status')
                    """)) {
                assertTrue(keys.next());
                assertEquals(3, keys.getInt(1));
            }
            sql.execute("""
                    CREATE TABLE bd_admin_role(role_key VARCHAR(40) PRIMARY KEY COMMENT '岗位编码')
                    ENGINE=InnoDB COMMENT='礼包并发测试岗位锁'
                    """);
            sql.execute("INSERT INTO bd_admin_role VALUES('root')");
        }
        var factory = new FlexSqlSessionFactoryBean();
        factory.setDataSource(new FlexDataSource("gift_bag_scratch", ds, false));
        var sessions = new SqlSessionTemplate(Objects.requireNonNull(factory.getObject()));
        sessions.getConfiguration().addMapper(GiftBagAdminMapper.class);
        var proxy = new ProxyFactory(new GiftBagAdminService(sessions.getMapper(GiftBagAdminMapper.class)));
        var transaction = new TransactionInterceptor();
        transaction.setTransactionManager(new FlexTransactionManager());
        transaction.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(transaction);
        return (GiftBagAdminService) proxy.getProxy();
    }

    private void verifyBags(UnpooledDataSource ds, GiftBagAdminService service) throws Exception {
        var form = new Form(null, null, "Winter", "", REWARD, 2,
                "2026-12-01 00:00:00", "2026-12-31 23:59:59", 10);
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var writers = List.of("first", "second").stream().map(actor -> pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                try {
                    service.create(form, actor);
                    return true;
                } catch (BizException duplicate) {
                    return false;
                }
            })).toList();
            assertNotEquals(writers.getFirst().get(10, TimeUnit.SECONDS), writers.getLast().get(10, TimeUnit.SECONDS));
        }
        var list = service.list("Win", 0, 1, 20);
        assertEquals(1, list.totalRow());
        Bag created = list.records().getFirst();
        long id = created.getId();
        assertEquals(0, created.getEnabled());
        assertEquals(form.exchangeEnd(), created.getExchangeEnd());
        assertEquals(64, created.getRevision().length());
        assertEquals(0, service.list("%", null, 1, 20).totalRow());
        assertEquals(0, service.list("", null, 2, 20).records().size());
        service.edit(permanent(created, REWARD));
        Bag updated = current(service, id);
        assertNull(updated.getExchangeStart());
        assertNull(updated.getExchangeEnd());
        assertNotEquals(created.getRevision(), updated.getRevision());
        assertThrows(BizException.class, () -> service.edit(permanent(created, REWARD)));
        service.toggle(new Switch(id, updated.getRevision(), 1));
        assertThrows(BizException.class, () -> service.remove(new Target(id, updated.getRevision())));
        Bag enabled = current(service, id);
        assertEquals(1, enabled.getEnabled());
        // 模拟 CDK 先获得礼包锁。删除事务只能在其提交后检查引用，不能留下悬空的批次。
        try (var pool = Executors.newSingleThreadExecutor(); var connection = ds.getConnection();
             var lock = connection.prepareStatement("SELECT id FROM xy_gift_bag WHERE id=? FOR UPDATE");
             var insert = connection.prepareStatement("INSERT INTO xy_cdk_batch(gift_bag_id,create_time) VALUES(?,NOW())")) {
            connection.setAutoCommit(false);
            lock.setLong(1, id);
            try (var rows = lock.executeQuery()) {
                assertTrue(rows.next());
            }
            var started = new CountDownLatch(1);
            var removal = pool.submit(() -> {
                started.countDown();
                assertThrows(BizException.class, () -> service.remove(new Target(id, enabled.getRevision())));
            });
            assertTrue(started.await(5, TimeUnit.SECONDS));
            insert.setLong(1, id);
            insert.executeUpdate();
            connection.commit();
            removal.get(10, TimeUnit.SECONDS);
        }
        assertEquals(1, current(service, id).getBatches());
        assertProtected(service, enabled);
        try (var connection = ds.getConnection(); var sql = connection.createStatement()) {
            sql.executeUpdate("DELETE FROM xy_cdk_batch");
            try (var insert = connection.prepareStatement("""
                    INSERT INTO portal_product(kind,title,price,gift_bag_id,enabled) VALUES('GIFT','Snow',0,?,1)
                    """)) {
                insert.setLong(1, id);
                insert.executeUpdate();
            }
            assertEquals(1, current(service, id).getPublished());
            assertProtected(service, enabled);
            sql.executeUpdate("UPDATE portal_product SET enabled=0");
            service.toggle(new Switch(id, enabled.getRevision(), 0));
            Bag disabled = current(service, id);
            assertEquals(1, disabled.getProducts());
            assertThrows(BizException.class, () -> service.remove(new Target(id, disabled.getRevision())));
            sql.executeUpdate("DELETE FROM portal_product");
            service.remove(new Target(id, disabled.getRevision()));
            assertEquals(0, service.list("", null, 1, 20).totalRow());
            var legacy = service.legacySave(form, null, "legacy");
            assertEquals("legacy", legacy.getCreateBy());
            assertEquals(1, legacy.getEnabled().intValue());
            service.legacyToggle(legacy.getId());
            assertEquals(0, current(service, legacy.getId()).getEnabled());
            service.legacyRemove(legacy.getId());
            assertEquals(0, service.list("", null, 1, 20).totalRow());
        }
    }

    private void assertProtected(GiftBagAdminService service, Bag bag) {
        assertThrows(BizException.class, () -> service.toggle(new Switch(bag.getId(), bag.getRevision(), 0)));
        assertThrows(BizException.class, () -> service.edit(permanent(bag, "{\"nx\":12}")));
        assertThrows(BizException.class, () -> service.legacyRemove(bag.getId()));
        assertThrows(BizException.class, () -> service.legacyToggle(bag.getId()));
        assertThrows(BizException.class, () -> service.legacySave(permanent(bag, "{\"nx\":12}"), 1, "other"));
        assertThrows(BizException.class, () -> service.legacySave(permanent(bag, REWARD), 0, "other"));
        assertEquals(1, current(service, bag.getId()).getEnabled());
        assertEquals(REWARD, current(service, bag.getId()).getRewardJson());
    }

    private Bag current(GiftBagAdminService service, long id) {
        return service.list(String.valueOf(id), null, 1, 20).records().getFirst();
    }

    private Form permanent(Bag bag, String reward) {
        return new Form(bag.getId(), bag.getRevision(), "Winter", "note", reward, 1, null, null, 3);
    }
}
