package org.gms.server.maps;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 独立进程运行，基线和候选使用相同 JVM 参数、机器、线程数和轮数，只切换 MapleMap 实现。
 * mvn -o test -Dtest=MapleMapBroadcastLoadTest -Dmaple.broadcast.load=true -DreuseForks=false
 *     -DargLine=-Xmx512m -Dmaple.broadcast.label=baseline -Dmaple.broadcast.rounds=4
 *
 * 封闭负载，四个线程分别持有互不重叠的移动角色。同一张无怪物地图，全员相互可见。
 * 延迟从组装本地输入至 handler 返回。接收端只统计交付，不含真实网络、加密、客户端渲染或数据库。
 * 慢端为确定性的有界消费模型，拒收是模拟器指标，不能据此推断线上丢包率。
 */
@EnabledIfSystemProperty(named = "maple.broadcast.load", matches = "true")
class MapleMapBroadcastLoadTest {
    private static final int WORKERS = 4;

    /** 独立复测 100 人短样本。每一组都先预热，同一 JVM 反复测量后再换实现。 */
    @Test
    @EnabledIfSystemProperty(named = "maple.broadcast.focus100", matches = "true")
    @Timeout(value = 3, unit = TimeUnit.MINUTES)
    void repeatWarmedHundredPlayerScene() throws Exception {
        String label = System.getProperty("maple.broadcast.label", "candidate");
        assertTrue(label.matches("[a-zA-Z0-9_-]{1,32}"));
        var scene = new MapleMapBroadcastFixture(100);
        var pool = Executors.newFixedThreadPool(WORKERS, Thread.ofPlatform().daemon().name("map-100-", 0).factory());
        try {
            for (int percent : new int[]{0, 1}) {
                run(pool, scene, 250, percent, null);
                run(pool, scene, 250, percent, null);
                for (int repeat = 1; repeat <= 3; repeat++) {
                    run(pool, scene, 500, percent, label + "_" + repeat);
                }
            }
        } finally {
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    @Test
    @Timeout(value = 3, unit = TimeUnit.MINUTES)
    void movementFanoutAtThreePopulationLevels() throws Exception {
        String label = System.getProperty("maple.broadcast.label", "candidate");
        assertTrue(label.matches("[a-zA-Z0-9_-]{1,32}"));
        int rounds = Integer.parseInt(System.getProperty("maple.broadcast.rounds", "4"));
        assertTrue(rounds >= 1 && rounds <= 20);
        System.out.printf(Locale.ROOT,
                "MAP_BROADCAST jdk=%s heapMax=%d cpu=%d workers=%d rounds=%d latency=handler_us transport=memory%n",
                Runtime.version(), Runtime.getRuntime().maxMemory(), Runtime.getRuntime().availableProcessors(), WORKERS, rounds);
        var pool = Executors.newFixedThreadPool(WORKERS, Thread.ofPlatform().daemon().name("map-load-", 0).factory());
        try {
            for (int count : new int[]{100, 500, 1000}) {
                var scene = new MapleMapBroadcastFixture(count);
                for (int slowPercent : new int[]{0, 1}) {
                    run(pool, scene, Math.max(1, 1000 / count), slowPercent, null);
                    run(pool, scene, rounds, slowPercent, label);
                }
            }
        } finally {
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    private static void run(ExecutorService pool, MapleMapBroadcastFixture scene, int rounds,
                            int slowPercent, String label) throws Exception {
        int count = scene.clients.length;
        int slow = count * slowPercent / 100;
        for (int i = 0; i < count; i++) scene.clients[i].reset(i < slow);
        long[] nanos = new long[count * rounds];
        var ready = new CountDownLatch(WORKERS);
        var go = new CountDownLatch(1);
        var jobs = new ArrayList<Future<Long>>(WORKERS);
        for (int worker = 0; worker < WORKERS; worker++) {
            int first = worker;
            jobs.add(pool.submit(() -> {
                ready.countDown();
                if (!go.await(20, TimeUnit.SECONDS)) throw new TimeoutException("start");
                long before = allocated();
                for (int r = 0; r < rounds; r++) {
                    for (int id = first; id < count; id += WORKERS) {
                        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                        long begin = System.nanoTime();
                        scene.move(id, id % 400 + r, 40);
                        nanos[r * count + id] = System.nanoTime() - begin;
                    }
                }
                return before < 0 ? -1L : allocated() - before;
            }));
        }
        assertTrue(ready.await(20, TimeUnit.SECONDS));
        var before = Gc.read();
        long start = System.nanoTime();
        go.countDown();
        long allocated = 0;
        for (var job : jobs) {
            long bytes = job.get(30, TimeUnit.SECONDS);
            allocated = bytes < 0 || allocated < 0 ? -1 : allocated + bytes;
        }
        long elapsed = System.nanoTime() - start;
        var after = Gc.read();

        long attempted = 0, accepted = 0, consumed = 0, rejected = 0, queued = 0, fastAccepted = 0;
        int highWater = 0;
        for (int i = 0; i < count; i++) {
            var sink = scene.clients[i];
            assertEquals((count - 1) * rounds, sink.attempts, "recipient " + i);
            assertEquals(sink.attempts, sink.accepted + sink.rejected);
            assertEquals(sink.accepted, sink.consumed + sink.queued);
            assertTrue(sink.highWater <= MapleMapBroadcastFixture.Sink.CAPACITY);
            if (i >= slow) {
                assertEquals(0, sink.rejected);
                fastAccepted += sink.accepted;
            } else {
                assertTrue(sink.rejected > 0);
            }
            attempted += sink.attempts;
            accepted += sink.accepted;
            consumed += sink.consumed;
            rejected += sink.rejected;
            queued += sink.queued;
            highWater = Math.max(highWater, sink.highWater);
        }
        assertEquals((long) nanos.length * (count - 1), attempted);
        assertEquals((long) (count - slow) * (count - 1) * rounds, fastAccepted);
        assertEquals(count, scene.map.getCharacters().size());
        if (label == null) return; // 预热同样核对逐角色计数，不计入结果。
        Arrays.sort(nanos);
        double seconds = elapsed / 1_000_000_000.0;
        System.out.printf(Locale.ROOT, "MAP_BROADCAST label=%s players=%d slow=%d moves=%d elapsedMs=%.3f "
                        + "attempts=%d accepted=%d fastAccepted=%d consumed=%d queued=%d rejected=%d queuePeak=%d "
                        + "movePerSec=%.0f acceptPerSec=%.0f p50us=%.3f p95us=%.3f p99us=%.3f "
                        + "gcCount=%d gcMs=%d workerAllocBytesPerMove=%d%n",
                label, count, slow, nanos.length, seconds * 1000, attempted, accepted, fastAccepted, consumed, queued,
                rejected, highWater, nanos.length / seconds, accepted / seconds, percentile(nanos, 50), percentile(nanos, 95),
                percentile(nanos, 99), after.count - before.count, after.millis - before.millis,
                allocated < 0 ? -1 : allocated / nanos.length);
    }

    private static double percentile(long[] sorted, int p) {
        return sorted[(sorted.length * p + 99) / 100 - 1] / 1000.0;
    }

    private static long allocated() {
        if (ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean
                && bean.isThreadAllocatedMemorySupported() && bean.isThreadAllocatedMemoryEnabled()) {
            return bean.getCurrentThreadAllocatedBytes();
        }
        return -1;
    }

    private record Gc(long count, long millis) {
        static Gc read() {
            long count = 0, millis = 0;
            for (var gc : ManagementFactory.getGarbageCollectorMXBeans()) {
                count += Math.max(0, gc.getCollectionCount());
                millis += Math.max(0, gc.getCollectionTime());
            }
            return new Gc(count, millis);
        }
    }
}
