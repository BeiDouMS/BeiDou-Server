package org.gms.management;

import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.gms.dao.mapper.CommerceMapper;
import org.gms.dao.mapper.ManagementAccessMapper;
import org.gms.dao.mapper.PortalContentMapper;
import org.gms.portal.commerce.Commerce;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** Opt-in isolated MySQL 8 contract test. Always creates a new, uniquely named database. */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class AdminScratchMysqlTest {
    @Test void migrationsPermissionsOptimisticPublishAndOneDeliveryUnderContention() throws Exception {
        String schema = "bd_test_" + UUID.randomUUID().toString().replace("-", "");
        String url = "jdbc:mysql://127.0.0.1:" + System.getenv("BD_SCRATCH_MYSQL_PORT") + "/";
        var ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, "root", System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
        try (var root = ds.getConnection(); var sql = root.createStatement()) {
            sql.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            ds.setUrl(url + schema);
            try {
                verify(ds);
            } finally {
                sql.execute("DROP DATABASE " + schema);
            }
        }
    }

    private void verify(UnpooledDataSource ds) throws Exception {
        try (var connection = ds.getConnection(); var sql = connection.createStatement()) {
            for (String script : List.of("V1.11.62__xy_cdk.sql", "V1.11.64__sponsor_enhance.sql")) {
                ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/" + script));
            }
            sql.execute("""
                INSERT INTO xy_gift_bag(id,enabled,exchange_mode,exchange_start,exchange_end,create_time,update_time) VALUES
                (21,1,1,NULL,NULL,NOW(),NOW()),(22,0,1,NULL,NULL,NOW(),NOW()),
                (23,1,2,NOW()-INTERVAL 2 DAY,NOW()-INTERVAL 1 DAY,NOW(),NOW()),
                (24,1,2,NOW()+INTERVAL 1 DAY,NOW()+INTERVAL 2 DAY,NOW(),NOW()),
                (25,1,2,NOW()-INTERVAL 1 DAY,NOW()+INTERVAL 1 DAY,NOW(),NOW())
                """);
            sql.execute("CREATE TABLE accounts (id INT PRIMARY KEY,name VARCHAR(30),webadmin INT,banned INT)");
            sql.execute("INSERT INTO accounts VALUES(1,'one',1,0),(2,'two',0,0),(3,'three',1,0)");
            for (String migration : new String[]{"102__portal_content", "103__portal_commerce", "104__management_access"}) {
                ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V1.12." + migration + ".sql"));
            }
        }
        var config = new Configuration(new Environment("test", new JdbcTransactionFactory(), ds));
        config.addMapper(CommerceMapper.class);
        config.addMapper(ManagementAccessMapper.class);
        config.addMapper(PortalContentMapper.class);
        var factory = new SqlSessionFactoryBuilder().build(config);
        try (var session = factory.openSession()) {
            var roles = session.getMapper(ManagementAccessMapper.class);
            assertTrue(AdminPermissions.from(roles.permissions(1)).can(AdminPermissions.INTERNAL));
            // 每个授权一行，同一角色可以拥有多条权限。
            var grants = roles.roles();
            assertEquals(java.util.Set.of("root", "support", "editor", "publisher", "operator",
                            "cashier", "reviewer", "delivery", "auditor", "gm"),
                    grants.stream().map(row -> row.get("roleKey")).collect(java.util.stream.Collectors.toSet()));
            assertEquals(java.util.Set.of("game:order:list", "game:order:receive"),
                    grants.stream().filter(row -> "cashier".equals(row.get("roleKey")))
                            .map(row -> row.get("grantKey")).collect(java.util.stream.Collectors.toSet()));
            var attempt = new ManagementAccessMapper.Attempt("tester", "game:inventory:edit", "POST /management/v1/inventory/edit");
            assertEquals(1, roles.beginAttempt(attempt));
            assertTrue(attempt.getId() > 0);
            assertEquals(1, roles.auditCount("tester", "game:inventory:edit", "pending", Long.MAX_VALUE));
            String operation = attempt.getOperation() + " character=12 item=33";
            assertEquals(1, roles.finishAttempt(attempt.getId(), operation, 20000));
            assertEquals(0, roles.finishAttempt(attempt.getId(), operation, 403));
            assertEquals(operation, roles.audit("tester", "", "success", Long.MAX_VALUE, 20, 0).getFirst().get("operation"));
            roles.record("tester", "game:cdk:codes", "POST /management/v1/cdk/codes", 403);
            roles.record("tester", "game:cdk:remove", "POST /management/v1/cdk/remove", 40002);
            assertEquals(1, roles.auditCount("tester", "game:cdk:codes", "rejected", Long.MAX_VALUE));
            assertEquals(1, roles.auditCount("tester", "", "error", Long.MAX_VALUE));
            assertEquals(0, roles.auditCount("tester", "game:cdk:export", "", Long.MAX_VALUE));
            assertTrue(roles.permissions(2).isEmpty());
            roles.assign(2,"cashier");
            var cashier = AdminPermissions.from(roles.permissions(2));
            assertTrue(cashier.can("game:order:receive"));
            assertFalse(cashier.can("game:order:review"));
            var news = session.getMapper(PortalContentMapper.class);
            var draft = new PortalContentMapper.Write();
            draft.setActor("one"); draft.setActorId(1); draft.setCategory("guide"); draft.setLocale("zh-CN");
            draft.setTitle("测试"); draft.setBody("说明");
            assertEquals(1, news.create(draft));
            draft.setVersion(news.get(draft.getId()).version());
            assertEquals(0, news.publish(draft));
            draft.setActor("three"); draft.setActorId(3);
            assertEquals(1, news.publish(draft));
            assertEquals(0, news.publish(draft));
            assertTrue(news.list("guide", "zh-CN", 10, 0).getFirst().enabled());
            assertEquals(1, news.published("guide","zh-CN").size());

            var orders = session.getMapper(CommerceMapper.class);
            var p = new Commerce.Product();
            p.setTitle("TEST"); p.setKind("TOPUP"); p.setPrice(1250); p.setAmount(100); p.setEnabled(true); p.setDescription("");
            assertEquals(1, orders.insertProduct(p));
            assertEquals(1, orders.products(false).size());
            for (long id = 21; id <= 25; id++) {
                var gift = new Commerce.Product();
                gift.setTitle("gift"); gift.setKind("GIFT"); gift.setEnabled(true); gift.setDescription("");
                gift.setGiftBagId(id);
                assertEquals(1, orders.insertProduct(gift));
            }
            assertEquals(6, orders.products(true).size());
            assertEquals(List.of(21L,25L), orders.products(false).stream().filter(row -> row.getGiftBagId() != null)
                    .map(Commerce.Product::getGiftBagId).toList());
            var order = new Commerce.Trade();
            order.setOrderNo("order_001"); order.setCharacterId(8); order.setAccountId(2);
            order.setTitle(p.getTitle()); order.setProductId(p.getId()); order.setProductVersion(1);
            order.setKind("TOPUP"); order.setPrice(1250); order.setAmount(100);
            order.setRequestKey("unique_request"); order.setFingerprint("a".repeat(64)); order.setStatus(Commerce.AWAITING);
            assertEquals(1, orders.insertTrade(order));
            var row = orders.byKey(2,"unique_request");
            assertNotNull(row.getCreatedAt());
            assertNull(orders.lock("order_001", 4));
            row.setPaymentRef("OFFLINE-001"); row.setReceivedBy(1);
            assertEquals(1, orders.move(row, Commerce.REVIEW, "record"));
            assertEquals(0, orders.move(row, Commerce.REVIEW, "stale"));
            row = orders.lock("order_001", null);
            row.setReviewedBy(3);
            assertEquals(1, orders.move(row, Commerce.PENDING, "approved"));
            assertEquals(1, orders.trades(null,8,Commerce.PENDING,null,10,0).size());
            session.commit();
        }
        try (var pool = Executors.newFixedThreadPool(8)) {
            var attempts = IntStream.range(0, 16).mapToObj(i -> pool.submit(() -> {
                try (var session = factory.openSession()) {
                    var orders = session.getMapper(CommerceMapper.class);
                    var row = orders.lock("order_001", null);
                    if (!Commerce.PENDING.equals(row.getStatus())) return 0;
                    assertEquals(1, orders.receipt(row.getOrderNo(), null, "", 100, null));
                    assertEquals(1, orders.move(row, Commerce.DELIVERED, "done"));
                    assertEquals(1, orders.audit(row.getOrderNo(), "DELIVERED", "ADMIN:3", "ok"));
                    session.commit();
                    return 1;
                }
            })).toList();
            int delivered = 0;
            for (var attempt : attempts) delivered += attempt.get(20, TimeUnit.SECONDS);
            assertEquals(1, delivered);
        }
        try (var session = factory.openSession()) {
            var orders = session.getMapper(CommerceMapper.class);
            assertEquals(1, orders.history("order_001").size());
            assertEquals(1250, orders.reconciliation().getFirst().price());
            assertEquals(Commerce.DELIVERED, orders.reconciliation().getFirst().status());
        }
    }
}
