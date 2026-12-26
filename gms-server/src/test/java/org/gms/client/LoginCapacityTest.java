package org.gms.client;

import com.sun.management.OperatingSystemMXBean;
import org.gms.util.BCrypt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** 只在独立测试 JVM 内比较同一份临时样本的正向登录校验，无账号输入、外部连接或数据库。 */
@EnabledIfSystemProperty(named = "maple.authProbe", matches = "true")
final class LoginCapacityTest {
    @Test @Timeout(value = 10, unit = TimeUnit.MINUTES)
    void compareCpuBudgets() throws Exception {
        String sample = UUID.randomUUID().toString();
        String stored = BCrypt.hashpw(sample, BCrypt.gensalt(12));
        int available = Runtime.getRuntime().availableProcessors();
        run(Math.min(available, 9), 12, sample, stored);
        if (available < 9) run(available, 96, sample, stored);
        for (int n : new int[]{9, 12, 16, 20, 20, 16, 12, 9}) {
            if (n <= available) run(n, 96, sample, stored);
        }
    }

    private static void run(int workers, int count, String sample, String stored) throws Exception {
        var cpu = ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class);
        try (var pool = LoginVerification.create(workers, count);
             var callers = Executors.newVirtualThreadPerTaskExecutor()) {
            var go = new CountDownLatch(1);
            var tasks = new ArrayList<Future<LoginVerification.Result>>();
            for (int n = 0; n < count; n++) {
                tasks.add(callers.submit(() -> {
                    go.await();
                    return LoginVerification.verify(pool, sample, stored, 180, TimeUnit.SECONDS);
                }));
            }
            long before = cpu.getProcessCpuTime();
            long start = System.nanoTime();
            go.countDown();
            for (var task : tasks) assertEquals(LoginVerification.Result.MATCH, task.get());
            double seconds = (System.nanoTime() - start) / 1e9;
            double busy = (cpu.getProcessCpuTime() - before) / 1e9;
            System.out.printf(Locale.ROOT,
                    "AUTH_CAPACITY workers=%d checks=%d elapsedSec=%.3f rate=%.3f cpuMsPerCheck=%.3f processCores=%.3f%n",
                    workers, count, seconds, count / seconds, busy * 1000 / count, busy / seconds);
        }
    }
}
