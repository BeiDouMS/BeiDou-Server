package org.gms.client;

import org.gms.util.BCrypt;
import org.gms.util.WindowsCpuAffinity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class LoginCpuPlanTest {
    @Test void requiresExplicitNonOverlappingPair() {
        for (String value : new String[]{"0", "", "-1", " 1", "0x1", "ffffg", "f".repeat(17)}) {
            assertThrows(IllegalArgumentException.class, () -> WindowsCpuAffinity.parse(value));
        }
        assertEquals(0, WindowsCpuAffinity.parse(null));
        assertEquals(Long.MIN_VALUE, WindowsCpuAffinity.parse("8000000000000000"));
        assertThrows(IllegalArgumentException.class, () -> new LoginCpuPlan(1, 0));
        assertThrows(IllegalArgumentException.class, () -> new LoginCpuPlan(0, 2));
        assertThrows(IllegalArgumentException.class, () -> new LoginCpuPlan(3, 6));
        assertThrows(IllegalArgumentException.class, () -> new LoginCpuPlan(1, 2).install(false));
        assertThrows(IllegalArgumentException.class, () -> new LoginCpuPlan(1, 6, 8));
        assertThrows(IllegalArgumentException.class, () -> new LoginCpuPlan(1, 6, 6));
        assertThrows(IllegalArgumentException.class, () -> new LoginCpuPlan(0, 0, 0, true));
        assertFalse(new LoginCpuPlan(1, 6, 2).performance());
        assertEquals(2, new LoginCpuPlan(1, 6, 2, true).requestedWorkers(0));
        assertEquals(7, new LoginCpuPlan(0, 0).requestedWorkers(7));
        var plan = new LoginCpuPlan(3, 60);
        assertEquals(4, plan.requestedWorkers(0));
        assertEquals(2, plan.requestedWorkers(2));
        assertEquals(4, plan.requestedWorkers(10));
        assertEquals(1, LoginVerification.budget(true, 24, plan.requestedWorkers(10), 1));
    }

    @Test @EnabledOnOs(OS.WINDOWS)
    void idleCoresReturnBeforeTheNextRequest() throws Exception {
        long allowed = WindowsCpuAffinity.current();
        assumeTrue(Long.bitCount(allowed) >= 3);
        long retained = Long.lowestOneBit(allowed);
        long spare = Long.lowestOneBit(allowed ^ retained);
        var cpu = new LoginCpuPlan(allowed ^ retained ^ spare, retained | spare, spare);
        try (var service = new LoginWorkerProcess(2, cpu)) {
            cpu.install(true);
            service.prepare();
            var child = ProcessHandle.of(service.pid()).orElseThrow();
            var hash = BCrypt.hashpw("test", BCrypt.gensalt(4));
            for (int cycle = 0; cycle < 3; cycle++) {
                assertFalse(service.idleCoresLent());
                service.lendIfIdle();
                assertTrue(service.idleCoresLent());
                assertEquals(0, service.lendFailures());
                assertEquals(retained, WindowsCpuAffinity.read(child));
                assertEquals(allowed ^ retained, WindowsCpuAffinity.current());
                assertTrue(service.check("test", hash, TimeUnit.SECONDS.toNanos(10)).matched());
                assertFalse(service.idleCoresLent());
                assertEquals(cpu.game(), WindowsCpuAffinity.current());
                assertEquals(cpu.worker(), WindowsCpuAffinity.read(child));
            }
        } finally {
            WindowsCpuAffinity.bind(ProcessHandle.current(), allowed);
        }
    }

    @Test @EnabledOnOs(OS.WINDOWS)
    void childUsesOneAllowedCpuBeforeAnyRequestAndParentIsUnchanged() throws Exception {
        long allowed = WindowsCpuAffinity.current();
        assumeTrue(Long.bitCount(allowed) > 1);
        long one = Long.lowestOneBit(allowed);
        try (var service = new LoginWorkerProcess(1, new LoginCpuPlan(allowed ^ one, one))) {
            service.prepare();
            var child = ProcessHandle.of(service.pid()).orElseThrow();
            assertEquals(one, WindowsCpuAffinity.read(child));
            assertEquals(allowed, WindowsCpuAffinity.current());
            assertEquals(0, service.replies());
            assertEquals(1, service.starts());
            assertThrows(IllegalArgumentException.class, () -> WindowsCpuAffinity.bind(child, 0));
            assertTrue(child.destroyForcibly());
            child.onExit().get(5, TimeUnit.SECONDS);
            Thread.sleep(2100);
            service.prepare();
            var replacement = ProcessHandle.of(service.pid()).orElseThrow();
            assertEquals(one, WindowsCpuAffinity.read(replacement));
            assertEquals(2, service.starts());
        }
    }
}
