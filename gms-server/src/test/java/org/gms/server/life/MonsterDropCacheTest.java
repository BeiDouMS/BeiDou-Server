package org.gms.server.life;

import org.apache.ibatis.session.Configuration;
import org.gms.dao.mapper.MonsterDropMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class MonsterDropCacheTest {
    @Test @Timeout(8) void concurrentMissesShareOneLoadAndReloadHasIndependentKeys() throws Exception {
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var calls = new AtomicInteger();
        var old = new MonsterDropCache(List.of(), id -> {
            calls.incrementAndGet();
            started.countDown();
            try {
                if (!release.await(4, TimeUnit.SECONDS)) throw new SQLException("timed out");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new SQLException(e);
            }
            return List.of(new MonsterDropEntry(id, 12, 1, 3, (short) 0));
        });
        try (var pool = Executors.newFixedThreadPool(12)) {
            var tasks = new ArrayList<Future<List<MonsterDropEntry>>>();
            for (int i = 0; i < 128; i++) tasks.add(pool.submit(() -> old.get(7)));
            try {
                assertTrue(started.await(2, TimeUnit.SECONDS));
                var next = new MonsterDropCache(List.of(), id -> List.of());
                assertTrue(next.get(7).isEmpty());
            } finally {
                release.countDown();
            }
            for (var task : tasks) assertEquals(7, task.get().getFirst().itemId);
            assertEquals(1, calls.get());
        }
    }

    @Test void failedReadIsRetriedButSuccessfulEmptyResultIsCached() throws Exception {
        var calls = new AtomicInteger();
        var cache = new MonsterDropCache(List.of(), id -> {
            if (calls.incrementAndGet() == 1) throw new SQLException("unavailable");
            return List.of();
        });
        assertThrows(SQLException.class, () -> cache.get(9));
        assertTrue(cache.get(9).isEmpty());
        assertTrue(cache.get(9).isEmpty());
        assertEquals(2, calls.get());
    }

    @Test void changingQuestPolicyDoesNotMixCumulativeWeights() {
        var cache = new MonsterDropCache(List.of(), id -> List.of());
        cache.chances(true).put(7, List.of(20, 60));
        cache.chances(false).put(7, List.of(0, 40));
        assertEquals(List.of(20, 60), cache.chances(true).get(7));
        assertEquals(List.of(0, 40), cache.chances(false).get(7));
    }

    @Test void dropMappingsResolveBothConstructors() throws Exception {
        var config = new Configuration();
        config.addMapper(MonsterDropMapper.class);
        for (var id : List.of("drop", "globalDrop")) {
            var result = config.getResultMap(MonsterDropMapper.class.getName() + "." + id);
            var args = result.getConstructorResultMappings();
            result.getType().getConstructor(args.stream().map(m -> m.getJavaType()).toArray(Class[]::new));
        }
    }
}
