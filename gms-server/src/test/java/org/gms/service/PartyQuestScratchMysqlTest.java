package org.gms.service;

import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.session.TransactionIsolationLevel;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.gms.dao.mapper.PartyQuestMapper;
import org.gms.dao.mapper.PartyQuestMapper.Member;
import org.gms.dao.mapper.PartyQuestMapper.Run;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/** 仅用于本机临时 MySQL 8。每次新建独立库，验证真实迁移、锁和重试。 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class PartyQuestScratchMysqlTest {
    private static final String KEY = "HenesysPQ";

    @Test void onlyOneChannelCanUseTheLastSlot() throws Exception {
        String schema = "bd_pq_test_" + UUID.randomUUID().toString().replace("-", "");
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
            for (String file : List.of("V1.11.51__create_party_quest_management", "V1.11.52__rebuild_pq_as_chain")) {
                ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/" + file + ".sql"));
            }
            sql.execute("""
                    INSERT INTO pq_visit_log (world_id,channel_id,pq_type,character_id,event_type,event_at)
                    VALUES (0,1,'HenesysPQ',11,'ENTER',NOW() - INTERVAL 1 DAY),
                           (0,1,'HenesysPQ',11,'ENTER',NOW() - INTERVAL 1 DAY),
                           (0,1,'HenesysPQ',12,'ENTER',NOW())
                    """);
            var migration = new ClassPathResource("db/migration/V1.12.105__party_quest_run.sql");
            ScriptUtils.executeSqlScript(connection, migration);
            ScriptUtils.executeSqlScript(connection, migration);
        }
        var config = new Configuration(new Environment("pq", new JdbcTransactionFactory(), ds));
        config.addMapper(PartyQuestMapper.class);
        var factory = new SqlSessionFactoryBuilder().build(config);
        try (var session = factory.openSession()) {
            var mapper = session.getMapper(PartyQuestMapper.class);
            mapper.save(KEY, "quest", 1, true, "");
            var legacy = new PartyQuestService(mapper).enterRun(run(0),
                    List.of(new Member(11, "leader"), new Member(12, "limited")));
            assertEquals(new PartyQuestRun.Denial("PartyQuest.limit", "limited"), legacy);
            session.commit();
        }
        int winner = -1;
        var barrier = new CyclicBarrier(8);
        try (var pool = Executors.newFixedThreadPool(8)) {
            var tasks = IntStream.range(1, 9).mapToObj(channel -> pool.submit(() -> {
                try (var session = factory.openSession(TransactionIsolationLevel.READ_COMMITTED)) {
                    var service = new PartyQuestService(session.getMapper(PartyQuestMapper.class));
                    barrier.await(10, TimeUnit.SECONDS);
                    var denied = service.enterRun(run(channel), group(channel));
                    session.commit();
                    if (denied == null) return channel;
                    assertEquals(new PartyQuestRun.Denial("PartyQuest.limit", "leader"), denied);
                    return -1;
                }
            })).toList();
            for (var task : tasks) {
                int channel = task.get(20, TimeUnit.SECONDS);
                if (channel < 0) continue;
                assertEquals(-1, winner);
                winner = channel;
            }
        }
        assertTrue(winner > 0);
        try (var session = factory.openSession()) {
            var mapper = session.getMapper(PartyQuestMapper.class);
            var service = new PartyQuestService(mapper);
            assertNull(service.enterRun(run(winner), group(winner)));
            service.completeRun(run(winner), group(winner), 1234L);
            service.completeRun(run(winner), group(winner), 5678L);
            session.commit();
            assertEquals(5, mapper.visits(KEY, null, null, "ENTER", null, null, 0, 20).size());
            var rows = mapper.visits(KEY, null, null, "COMPLETE", null, null, 0, 20);
            assertEquals(2, rows.size());
            rows.forEach(row -> assertEquals(1234L, ((Number) row.get("durationMs")).longValue()));
        }
    }

    private Run run(int channel) {
        return new Run("run-" + channel, KEY, 0, channel);
    }

    private List<Member> group(int channel) {
        return List.of(new Member(11, "leader"), new Member(20 + channel, "member"));
    }
}
