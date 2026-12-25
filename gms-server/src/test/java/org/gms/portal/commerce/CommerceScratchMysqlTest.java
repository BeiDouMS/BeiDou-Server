package org.gms.portal.commerce;

import com.mybatisflex.core.datasource.FlexDataSource;
import com.mybatisflex.spring.FlexSqlSessionFactoryBean;
import com.mybatisflex.spring.FlexTransactionManager;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.gms.dao.mapper.BattlePassClaimMapper;
import org.gms.dao.mapper.BattlePassLevelMapper;
import org.gms.dao.mapper.BattlePassProgressMapper;
import org.gms.dao.mapper.BattlePassSeasonMapper;
import org.gms.dao.mapper.CdkBatchMapper;
import org.gms.dao.mapper.CharacterSponsorMapper;
import org.gms.dao.mapper.CommerceDailyMapper;
import org.gms.dao.mapper.CommerceGameMapper;
import org.gms.dao.mapper.CommerceMapper;
import org.gms.dao.mapper.GiftBagMapper;
import org.gms.dao.mapper.PortalPlayerMapper;
import org.gms.dao.mapper.SponsorClaimMapper;
import org.gms.dao.mapper.SponsorConfigMapper;
import org.gms.dao.mapper.SponsorRewardMapper;
import org.gms.dao.mapper.SponsorSkillGrantMapper;
import org.gms.dao.mapper.SponsorSkillOptionMapper;
import org.gms.exception.BizException;
import org.gms.manager.ServerManager;
import org.gms.net.server.Server;
import org.gms.net.server.coordinator.session.SessionCoordinator;
import org.gms.portal.PortalOwnership;
import org.gms.portal.commerce.Commerce.Action;
import org.gms.portal.commerce.Commerce.Collection;
import org.gms.portal.commerce.Commerce.OrderView;
import org.gms.portal.commerce.Commerce.Product;
import org.gms.portal.commerce.Commerce.Purchase;
import org.gms.portal.commerce.Commerce.Redemption;
import org.gms.portal.commerce.Commerce.Review;
import org.gms.service.BattlePassService;
import org.gms.service.GiftBagService;
import org.gms.service.SponsorService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import javax.sql.DataSource;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BiPredicate;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

/**
 * 仅允许显式指定本机临时 MySQL。使用独立库、真实事务代理和业务 Mapper。
 * 不加载应用配置，不启动游戏，不连接支付渠道。不依赖业务库的账号、角色或物品。
 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class CommerceScratchMysqlTest extends CommerceTestContext {
    private static final int BUYER = 10;
    private static final int HERO = 20;
    private static final String FAULT = "SCRATCH_ABORT_FINAL_AUDIT";

    @Test
    void isolatedOrderAndAssetTransactions() throws Exception {
        int port = Integer.parseInt(System.getenv("BD_SCRATCH_MYSQL_PORT"));
        assertTrue(port >= 1024 && port <= 65535 && port != 3306);
        String url = "jdbc:mysql://127.0.0.1:" + port + "/";
        String schema = "bd_test_commerce_" + UUID.randomUUID().toString().replace("-", "");
        var ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url,
                "root", System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
        try (var root = ds.getConnection(); var sql = root.createStatement()) {
            sql.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            try {
                ds.setUrl(url + schema);
                var check = new JdbcTemplate(ds);
                assertEquals(schema, check.queryForObject("SELECT DATABASE()", String.class));
                migrate(ds);
                prepareOfflineWorld();
                var services = new Services(ds);
                var commerce = services.commerce();
                var order = reviewedOrder(commerce);
                verifyOnlineAndFailure(check, commerce, order);
                raceDelivery(commerce, order);
                verifyOneCredit(check, commerce, order);
                verifyMembership(check, commerce);
                verifyRedemption(check, commerce);
                verifyDailyReward(check, services.daily());
                verifyDailyCommitLost(check, services);
            } finally {
                sql.execute("DROP DATABASE " + schema);
            }
        }
    }

    private static void migrate(DataSource ds) throws Exception {
        try (var connection = ds.getConnection(); var sql = connection.createStatement()) {
            sql.execute("""
                    CREATE TABLE accounts (id INT PRIMARY KEY, name VARCHAR(30) UNIQUE, webadmin INT,
                        banned INT DEFAULT 0, loggedin INT DEFAULT 0, nxCredit INT DEFAULT 0,
                        maplePoint INT DEFAULT 0) ENGINE=InnoDB
                    """);
            sql.execute("""
                    CREATE TABLE characters (id INT PRIMARY KEY, accountid INT, name VARCHAR(30), meso BIGINT DEFAULT 123,
                        KEY(accountid)) ENGINE=InnoDB
                    """);
            sql.execute("""
                    INSERT INTO accounts(id,name,webadmin) VALUES
                    (10,'buyer',0),(11,'other',0),(31,'cashier',1),(32,'reviewer',1)
                    """);
            sql.execute("INSERT INTO characters(id,accountid,name) VALUES (20,10,'hero'),(21,11,'otherHero')");
            for (String file : List.of("V1.0.9__create_dueyi", "V1.1.2__create_extend_value",
                    "V1.11.58__xy_sponsor", "V1.11.62__xy_cdk", "V1.11.63__xy_battlepass",
                    "V1.11.64__sponsor_enhance", "V1.12.103__portal_commerce")) {
                ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/" + file + ".sql"));
            }
            sql.execute("""
                    INSERT INTO xy_battlepass_season(name,start_time,end_time,exp_per_sponsor,create_time,update_time)
                    VALUES('fixture',NOW()-INTERVAL 2 DAY,NOW()+INTERVAL 2 DAY,2,NOW(),NOW())
                    """);
        }
    }

    private static void prepareOfflineWorld() {
        // 仅隔离旧版 Server 的静态 bean 查找。保留真实离线判断，世界及会话均为空。
        var context = mock(ApplicationContext.class);
        try (var manager = mockStatic(ServerManager.class)) {
            manager.when(ServerManager::getApplicationContext).thenReturn(context);
            assertTrue(Server.getInstance().getWorlds().isEmpty());
            assertFalse(SessionCoordinator.getInstance().isAccountOnline(BUYER));
        }
    }

    private static OrderView reviewedOrder(CommerceService service) {
        Product product = publish(service, "TOPUP", 1250, 100, 0);
        Purchase request = new Purchase(HERO, product.getId(), product.getVersion(), "first-intent");
        assertThrows(BizException.class, () -> as("11", "ROLE_PORTAL", () -> service.purchase(request)));
        var order = player(() -> service.purchase(request));
        String number = order.orderNo();
        assertEquals(Commerce.AWAITING, order.status());
        assertEquals(1250, order.price());
        assertEquals(100, order.amount());
        assertEquals(number, player(() -> service.purchase(request)).orderNo());
        assertThrows(BizException.class, () -> admin("cashier",
                () -> service.receive(number, new Collection("receipt-01", 1, "invalid amount"))));
        var receipt = new Collection("receipt-01", 1250, "verified");
        assertEquals(Commerce.REVIEW, admin("cashier", () -> service.receive(number, receipt)).status());
        assertEquals(Commerce.REVIEW, admin("cashier", () -> service.receive(number, receipt)).status());
        var review = new Review(true, "verified independently");
        assertThrows(BizException.class, () -> admin("cashier", () -> service.review(number, review)));
        assertThrows(BizException.class, () -> player(() -> service.claim(number)));
        var approved = admin("reviewer", () -> service.review(number, review));
        assertEquals(Commerce.PENDING, approved.status());
        assertEquals(31, approved.receivedBy());
        assertEquals(32, approved.reviewedBy());
        assertEquals(Commerce.PENDING, admin("reviewer", () -> service.review(number, review)).status());

        var duplicate = player(() -> service.purchase(
                new Purchase(HERO, product.getId(), product.getVersion(), "second-intent")));
        assertThrows(BizException.class, () -> admin("cashier", () -> service.receive(duplicate.orderNo(),
                new Collection("RECEIPT-01", 1250, "same external reference"))));
        assertEquals(Commerce.CANCELLED, player(() -> service.cancel(duplicate.orderNo())).status());
        return approved;
    }

    private static void verifyOnlineAndFailure(JdbcTemplate check, CommerceService service, OrderView order) {
        String no = order.orderNo();
        check.update("UPDATE accounts SET loggedin=2 WHERE id=?", BUYER);
        assertThrows(BizException.class, () -> player(() -> service.claim(no)));
        assertThrows(BizException.class, () -> as("11", "ROLE_PORTAL", () -> service.claim(no)));
        assertPending(check, no);
        check.update("UPDATE accounts SET loggedin=0 WHERE id=?", BUYER);
        // 这次审计在余额、战令、每日赞助、回执与状态更新之后执行。故障必须回滚全部写入。
        check.execute("CREATE TRIGGER stop_final_audit BEFORE INSERT ON portal_trade_audit FOR EACH ROW "
                + "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='" + FAULT + "'");
        try {
            RuntimeException failure = assertThrows(RuntimeException.class, () -> player(() -> service.claim(no)));
            Throwable root = failure;
            while (root.getCause() != null) root = root.getCause();
            assertTrue(String.valueOf(root.getMessage()).contains(FAULT), failure::toString);
        } finally {
            check.execute("DROP TRIGGER stop_final_audit");
        }
        // 所有检查都通过未加入业务事务的独立连接重新读库。
        assertPending(check, no);
    }

    private static void assertPending(JdbcTemplate check, String no) {
        assertEquals(Commerce.PENDING, check.queryForObject(
                "SELECT status FROM portal_trade WHERE order_no=?", String.class, no));
        assertEquals(3, check.queryForObject(
                "SELECT COUNT(*) FROM portal_trade_audit WHERE target=?", Integer.class, no));
        for (String table : List.of("xy_character_sponsor", "xy_sponsor_ledger", "xy_sponsor_audit",
                "xy_battlepass_progress", "extend_value", "portal_delivery")) {
            assertEquals(0, check.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class), table);
        }
    }

    private static void raceDelivery(CommerceService service, OrderView order) throws Exception {
        var gate = new CountDownLatch(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var claim = pool.submit(() -> {
                gate.countDown();
                assertTrue(gate.await(10, TimeUnit.SECONDS));
                return player(() -> service.claim(order.orderNo()));
            });
            var retry = pool.submit(() -> {
                gate.countDown();
                assertTrue(gate.await(10, TimeUnit.SECONDS));
                return admin("reviewer", () -> service.fulfill(order.orderNo(), new Action("offline delivery")));
            });
            OrderView fromPlayer = claim.get(30, TimeUnit.SECONDS);
            OrderView fromAdmin = retry.get(30, TimeUnit.SECONDS);
            assertEquals(Commerce.DELIVERED, fromPlayer.status());
            assertNull(fromPlayer.paymentRef());
            assertEquals(Commerce.DELIVERED, fromAdmin.status());
            assertEquals("RECEIPT-01", fromAdmin.paymentRef());
        }
    }

    private static void verifyOneCredit(JdbcTemplate check, CommerceService service, OrderView order) {
        String no = order.orderNo();
        assertEquals(Commerce.DELIVERED, player(() -> service.claim(no)).status());
        assertEquals(Commerce.DELIVERED, admin("cashier", () -> service.fulfill(no, new Action("retry"))).status());
        assertEquals(List.of("CREATE", Commerce.REVIEW, Commerce.PENDING, Commerce.DELIVERED),
                admin("reviewer", () -> service.history(no)).stream().map(Commerce.Audit::action).toList());
        var wallet = player(() -> service.catalog(HERO));
        assertEquals(100, wallet.balance());
        assertEquals(100, wallet.totalSponsor());
        assertEquals("100", check.queryForObject(
                "SELECT extend_value FROM extend_value WHERE extend_id='20' AND extend_type=22 AND extend_name='每日赞助'",
                String.class));
        assertEquals(200, check.queryForObject(
                "SELECT exp FROM xy_battlepass_progress WHERE character_id=?", Integer.class, HERO));
        assertEquals(100, check.queryForObject(
                "SELECT amount FROM xy_sponsor_ledger WHERE ref_id=?", Integer.class, no));
        assertEquals(100, check.queryForObject(
                "SELECT amount FROM xy_sponsor_audit WHERE detail=?", Integer.class, no));
        assertEquals(100, check.queryForObject(
                "SELECT balance_after FROM portal_delivery WHERE order_no=?", Integer.class, no));
    }

    private static void verifyMembership(JdbcTemplate check, CommerceService service) {
        var card = publish(service, "MEMBER", 30, 0, 30);
        var purchase = new Purchase(HERO, card.getId(), card.getVersion(), "month-card");
        OrderView first = player(() -> service.purchase(purchase));
        assertEquals(Commerce.DELIVERED, first.status());
        String expiry = player(() -> service.catalog(HERO)).membershipUntil();
        assertNotNull(expiry);
        assertEquals(first.orderNo(), player(() -> service.purchase(purchase)).orderNo());
        var wallet = player(() -> service.catalog(HERO));
        assertEquals(expiry, wallet.membershipUntil());
        assertEquals(100, wallet.totalSponsor());
        assertEquals(70, wallet.balance());
        assertEquals(70, check.queryForObject(
                "SELECT balance_after FROM portal_delivery WHERE order_no=?", Integer.class, first.orderNo()));
    }

    private static void verifyRedemption(JdbcTemplate check, CommerceService service) {
        String code = "0123456789ABCDEF0123";
        check.update("INSERT INTO xy_cdk_batch(id,total_count,reward_json,create_time) VALUES(1,1,?,NOW())",
                "{\"nx\":17,\"maple\":9,\"meso\":2000}");
        check.update("INSERT INTO xy_cdk_code(batch_id,code,create_time) VALUES(1,?,NOW())", code);
        var request = new Redemption(HERO, code, "redeem-one");
        var sent = player(() -> service.redeem(request));
        assertEquals(Commerce.DELIVERED, sent.status());
        assertEquals(sent.orderNo(), player(() -> service.redeem(request)).orderNo());
        assertThrows(BizException.class, () -> player(() ->
                service.redeem(new Redemption(HERO, code, "redeem-new"))));
        assertEquals(1, check.queryForObject("SELECT exchange_count FROM xy_cdk_code", Integer.class));
        assertEquals(1, check.queryForObject("SELECT used_count FROM xy_cdk_batch", Integer.class));
        assertEquals(1, check.queryForObject("SELECT COUNT(*) FROM xy_cdk_exchange_log", Integer.class));
        assertEquals(17, check.queryForObject("SELECT nxCredit FROM accounts WHERE id=?", Integer.class, BUYER));
        assertEquals(9, check.queryForObject("SELECT maplePoint FROM accounts WHERE id=?", Integer.class, BUYER));
        assertEquals(sent.packageIds(), check.queryForObject(
                "SELECT CAST(PackageId AS CHAR) FROM dueypackages WHERE ReceiverId=? AND Mesos=2000",
                String.class, HERO));
    }

    /** 模拟在线角色钱包的提交协议。传入新余额，仅在数据库提交成功后更新内存。 */
    private static final class OnlineWallet implements CommerceDailyReward.Wallet {
        private long mesos = 123L;
        private int nx = 17;

        @Override public synchronized boolean credit(BiPredicate<Long, Integer> commit) {
            if (!commit.test(mesos + 2_000_000L, nx + 10_000)) return false;
            mesos += 2_000_000L;
            nx += 10_000;
            return true;
        }
    }

    private static void verifyDailyReward(JdbcTemplate check, CommerceDailyReward daily) throws Exception {
        var wallet = new OnlineWallet();
        assertEquals("UNAVAILABLE", daily.claim(BUYER, HERO, wallet));
        check.update("UPDATE accounts SET loggedin=2 WHERE id=?", BUYER);
        assertEquals("UNAVAILABLE", daily.claim(BUYER, 21, wallet));
        String expiryWhere = " WHERE extend_id='20' AND extend_type=21 AND extend_name=?";
        String current = check.queryForObject("SELECT extend_value FROM extend_value" + expiryWhere,
                String.class, CommerceDelivery.MONTH_CARD);
        check.update("UPDATE extend_value SET extend_value='1'" + expiryWhere, CommerceDelivery.MONTH_CARD);
        assertEquals("EXPIRED", daily.claim(BUYER, HERO, wallet));
        check.update("UPDATE extend_value SET extend_value=?" + expiryWhere, current, CommerceDelivery.MONTH_CARD);

        // 旧脚本以 update_time 或 create_time 判定当天，旧键跨天残留时不能阻止新日领取。
        LocalDate today = LocalDate.now();
        check.update("""
                INSERT INTO extend_value(extend_id,extend_type,extend_name,extend_value,create_time,update_time)
                VALUES('20',22,'超级月卡工资','1',?,?)
                """, today.minusDays(1).atStartOfDay(), today.atStartOfDay());
        assertEquals("CLAIMED", daily.claim(BUYER, HERO, wallet));
        check.update("UPDATE extend_value SET update_time=NULL WHERE extend_id='20' "
                + "AND extend_type=22 AND extend_name='超级月卡工资'");

        // 日领回执在点券和金币写入之后。拒绝它时数据库与内存都必须保留原余额。
        check.execute("CREATE TRIGGER stop_daily_marker BEFORE INSERT ON extend_value FOR EACH ROW "
                + "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='SCRATCH_ABORT_DAILY_MARKER'");
        try {
            assertEquals("UNAVAILABLE", daily.claim(BUYER, HERO, wallet));
        } finally {
            check.execute("DROP TRIGGER stop_daily_marker");
        }
        assertEquals(17, wallet.nx);
        assertEquals(123L, wallet.mesos);
        assertEquals(17, check.queryForObject("SELECT nxCredit FROM accounts WHERE id=?", Integer.class, BUYER));
        assertEquals(123L, check.queryForObject("SELECT meso FROM characters WHERE id=?", Long.class, HERO));
        assertEquals(0, check.queryForObject("SELECT COUNT(*) FROM extend_value" + expiryWhere,
                Integer.class, CommerceDailyReward.LAST_CLAIM));

        // 两个独立内存快照同时申请，避免依赖同一对象的 synchronized 隐藏真实数据库竞争。
        var challenger = new OnlineWallet();
        var gate = new CountDownLatch(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> raceDaily(gate, daily, wallet));
            var b = pool.submit(() -> raceDaily(gate, daily, challenger));
            String first = a.get(30, TimeUnit.SECONDS);
            String second = b.get(30, TimeUnit.SECONDS);
            assertEquals(List.of("CLAIMED", "GRANTED"), List.of(first, second).stream().sorted().toList());
            var credited = first.equals("GRANTED") ? wallet : challenger;
            var refused = first.equals("GRANTED") ? challenger : wallet;
            assertEquals("CLAIMED", daily.claim(BUYER, HERO, credited));
            assertEquals(10_017, credited.nx);
            assertEquals(2_000_123L, credited.mesos);
            assertEquals(17, refused.nx);
            assertEquals(123L, refused.mesos);
        }
        assertEquals(10_017, check.queryForObject("SELECT nxCredit FROM accounts WHERE id=?", Integer.class, BUYER));
        assertEquals(2_000_123L, check.queryForObject("SELECT meso FROM characters WHERE id=?", Long.class, HERO));
        assertEquals(Long.toString(today.toEpochDay()), check.queryForObject(
                "SELECT extend_value FROM extend_value" + expiryWhere, String.class, CommerceDailyReward.LAST_CLAIM));
    }

    private static String raceDaily(CountDownLatch gate, CommerceDailyReward daily, OnlineWallet wallet)
            throws InterruptedException {
        gate.countDown();
        assertTrue(gate.await(10, TimeUnit.SECONDS));
        return daily.claim(BUYER, HERO, wallet);
    }

    /** 在真实 MySQL 提交结束后丢失一次确认。后续核对回执和重试均走真实事务。 */
    private static final class LostCommitAck implements PlatformTransactionManager {
        private final PlatformTransactionManager delegate;
        private boolean injected;

        LostCommitAck(PlatformTransactionManager delegate) {
            this.delegate = delegate;
        }

        @Override public TransactionStatus getTransaction(TransactionDefinition definition) {
            return delegate.getTransaction(definition);
        }

        @Override public void commit(TransactionStatus status) {
            delegate.commit(status);
            if (!injected) {
                injected = true;
                throw new IllegalStateException("SCRATCH_DAILY_COMMIT_ACK_LOST");
            }
        }

        @Override public void rollback(TransactionStatus status) {
            delegate.rollback(status);
        }
    }

    private static void verifyDailyCommitLost(JdbcTemplate check, Services services) {
        // 第二个账号独立领取，保留第一个角色的并发结果。
        int owner = 11, cid = 21;
        var wallet = new OnlineWallet();
        assertEquals(1, check.update("UPDATE accounts SET loggedin=2, nxCredit=? WHERE id=?", wallet.nx, owner));
        assertEquals(1, check.update("""
                INSERT INTO extend_value(extend_id,extend_type,extend_name,extend_value)
                SELECT '21',21,extend_name,extend_value FROM extend_value
                 WHERE extend_id='20' AND extend_type=21 AND extend_name=?
                """, CommerceDelivery.MONTH_CARD));
        var fault = new LostCommitAck(services.transactions);
        var daily = services.daily(fault);
        assertEquals("GRANTED", daily.claim(owner, cid, wallet));
        assertTrue(fault.injected);
        String marker = "SELECT extend_value FROM extend_value WHERE extend_id=? AND extend_type=21 AND extend_name=?";
        String key = "super_monthcard_last_receipt";
        String receipt = check.queryForObject(marker, String.class, Integer.toString(cid), key);
        assertNotNull(receipt);
        assertFalse(receipt.isBlank());
        assertNotEquals(check.queryForObject(marker, String.class, Integer.toString(HERO), key), receipt);
        assertEquals(Long.toString(LocalDate.now().toEpochDay()),
                check.queryForObject(marker, String.class, Integer.toString(cid), CommerceDailyReward.LAST_CLAIM));
        assertDailyCredit(check, owner, cid, wallet);
        assertEquals("CLAIMED", daily.claim(owner, cid, wallet));
        assertEquals(receipt, check.queryForObject(marker, String.class, Integer.toString(cid), key));
        assertDailyCredit(check, owner, cid, wallet);
    }

    private static void assertDailyCredit(JdbcTemplate check, int owner, int cid, OnlineWallet wallet) {
        assertEquals(10_017, wallet.nx);
        assertEquals(2_000_123L, wallet.mesos);
        assertEquals(wallet.nx, check.queryForObject("SELECT nxCredit FROM accounts WHERE id=?", Integer.class, owner));
        assertEquals(wallet.mesos, check.queryForObject("SELECT meso FROM characters WHERE id=?", Long.class, cid));
    }

    private static Product publish(CommerceService service, String kind, int price, int amount, int days) {
        var product = new Product();
        product.setTitle("Fixture " + kind);
        product.setKind(kind);
        product.setPrice(price);
        product.setAmount(amount);
        product.setDurationDays(days);
        product.setEnabled(true);
        return admin("cashier", () -> service.save(product));
    }

    private static <T> T player(Supplier<T> work) {
        return as(Integer.toString(BUYER), "ROLE_PORTAL", work);
    }

    private static <T> T admin(String name, Supplier<T> work) {
        return as(name, "ROLE_ADMIN", work);
    }

    private static <T> T as(String name, String role, Supplier<T> work) {
        var before = SecurityContextHolder.getContext();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(
                name, null, List.of(new SimpleGrantedAuthority(role))));
        try {
            SecurityContextHolder.setContext(context);
            return work.get();
        } finally {
            SecurityContextHolder.setContext(before);
        }
    }

    /** 直接连接临时数据源，避免 Spring Boot 自动读取业务连接配置。 */
    private static final class Services {
        private final FlexDataSource ds;
        private final SqlSessionTemplate sessions;
        private final FlexTransactionManager transactions = new FlexTransactionManager();

        Services(DataSource source) throws Exception {
            ds = new FlexDataSource("commerce_scratch", source, false);
            var factory = new FlexSqlSessionFactoryBean();
            factory.setDataSource(ds);
            var built = Objects.requireNonNull(factory.getObject());
            built.getConfiguration().setMapUnderscoreToCamelCase(true);
            sessions = new SqlSessionTemplate(built);
        }

        private <T> T mapper(Class<T> type) {
            if (!sessions.getConfiguration().hasMapper(type)) sessions.getConfiguration().addMapper(type);
            return sessions.getMapper(type);
        }

        CommerceDailyReward daily() {
            return daily(transactions);
        }

        CommerceDailyReward daily(PlatformTransactionManager manager) {
            return new CommerceDailyReward(mapper(CommerceGameMapper.class), mapper(CommerceDailyMapper.class), manager);
        }

        private <T> T transactional(T target) {
            var tx = new TransactionInterceptor();
            tx.setTransactionManager(transactions);
            tx.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
            var proxy = new ProxyFactory(target);
            proxy.setProxyTargetClass(true);
            proxy.addAdvice(tx);
            @SuppressWarnings("unchecked")
            T result = (T) proxy.getProxy();
            return result;
        }

        CommerceService commerce() {
            var game = mapper(CommerceGameMapper.class);
            var orders = mapper(CommerceMapper.class);
            var ownership = new PortalOwnership(mapper(PortalPlayerMapper.class));
            var sponsor = transactional(new SponsorService(mapper(CharacterSponsorMapper.class), game,
                    mapper(SponsorConfigMapper.class), mapper(SponsorRewardMapper.class), mapper(SponsorClaimMapper.class),
                    mapper(SponsorSkillOptionMapper.class), mapper(SponsorSkillGrantMapper.class)));
            var pass = transactional(new BattlePassService(mapper(BattlePassSeasonMapper.class),
                    mapper(BattlePassLevelMapper.class), mapper(BattlePassProgressMapper.class),
                    mapper(BattlePassClaimMapper.class), sponsor));
            var bags = transactional(new GiftBagService(mapper(GiftBagMapper.class), mapper(CdkBatchMapper.class)));
            var delivery = transactional(new CommerceDelivery(game, orders, sponsor, pass, ds));
            return transactional(new CommerceService(orders, game, ownership, delivery, bags));
        }
    }
}
