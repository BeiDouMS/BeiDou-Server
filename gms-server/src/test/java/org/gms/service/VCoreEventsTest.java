package org.gms.service;

import org.gms.client.Character;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

@ExtendWith(OfflineGameContext.class)
@Timeout(25)
public class VCoreEventsTest {
    private static final AtomicInteger initialized = new AtomicInteger();
    private static final AtomicInteger casts = new AtomicInteger();
    private static final AtomicInteger hits = new AtomicInteger();
    private static final AtomicReference<Character> actor = new AtomicReference<>();
    private static final AtomicReference<Map<Integer, Integer>> damage = new AtomicReference<>();

    /** 真实静态入口和初始化，未使用静态方法模拟。 */
    public static final class Installed {
        static { initialized.incrementAndGet(); }

        public static void skill(Character owner) {
            actor.set(owner);
            casts.incrementAndGet();
        }

        public static void attack(Character owner, Map<Integer, Integer> lines) {
            actor.set(owner);
            damage.set(lines);
            hits.incrementAndGet();
        }
    }

    @Test void oneLazyBindingDeliversAllConcurrentCallsWithOriginalArguments() throws Exception {
        var owner = mock(Character.class);
        var lines = Map.of(741, 2, 936, 4);
        var lookups = new AtomicInteger();
        var listener = new VCoreEvents.Listener(() -> {
            lookups.incrementAndGet();
            return Class.forName(Installed.class.getName(), false, getClass().getClassLoader());
        });
        assertEquals(0, lookups.get());
        assertEquals(0, initialized.get());
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(8)) {
            var tasks = new ArrayList<Future<?>>();
            for (int i = 0; i < 32; i++) {
                tasks.add(pool.submit(() -> {
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    listener.skill(owner);
                    listener.attack(owner, lines);
                    return null;
                }));
            }
            start.countDown();
            for (var task : tasks) task.get(10, TimeUnit.SECONDS);
        }
        assertEquals(1, lookups.get());
        assertEquals(1, initialized.get());
        assertEquals(32, casts.get());
        assertEquals(32, hits.get());
        assertSame(owner, actor.get());
        assertSame(lines, damage.get());
    }

    @Test void onlyAnAbsentExtensionCanBeSkipped() {
        var lookups = new AtomicInteger();
        var missing = new VCoreEvents.Listener(() -> {
            lookups.incrementAndGet();
            throw new ClassNotFoundException();
        });
        missing.skill(null);
        missing.attack(null, Map.of());
        assertEquals(1, lookups.get());
        var broken = new VCoreEvents.Listener(() -> { throw new NoClassDefFoundError(); });
        assertThrows(NoClassDefFoundError.class, () -> broken.skill(null));

        // 真实部署路径在未安装和已安装特殊核心时都应接受空事件。
        VCoreEvents.skill(null);
        VCoreEvents.attack(null, Map.of());
    }

    public static final class Invalid {
        static { initialized.incrementAndGet(); }
        public static void skill(Character owner) { throw new AssertionError(); }
        public static int attack(Character owner, Map<Integer, Integer> lines) { throw new AssertionError(); }
    }

    @Test void bothSignaturesAreCheckedBeforeAnyCallbackOrClassInitialization() {
        int before = initialized.get();
        var listener = new VCoreEvents.Listener(() -> Invalid.class);
        var failure = assertThrows(IllegalStateException.class, () -> listener.skill(null));
        assertInstanceOf(NoSuchMethodException.class, failure.getCause());
        assertEquals(before, initialized.get());
    }

    public static final class Faulty {
        public static void skill(Character owner) { throw new IllegalArgumentException(); }
        public static void attack(Character owner, Map<Integer, Integer> lines) { throw new AssertionError(); }
    }

    @Test void implementationFailuresReachTheCaller() {
        var listener = new VCoreEvents.Listener(() -> Faulty.class);
        assertThrows(IllegalArgumentException.class, () -> listener.skill(null));
        assertThrows(AssertionError.class, () -> listener.attack(null, Map.of()));
    }
}
