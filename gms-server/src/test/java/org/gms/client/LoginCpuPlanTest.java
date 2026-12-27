package org.gms.client;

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
        assertEquals(7, new LoginCpuPlan(0, 0).requestedWorkers(7));
        var plan = new LoginCpuPlan(3, 60);
        assertEquals(4, plan.requestedWorkers(0));
        assertEquals(2, plan.requestedWorkers(2));
        assertEquals(4, plan.requestedWorkers(10));
        assertEquals(1, LoginVerification.budget(true, 24, plan.requestedWorkers(10), 1));
    }

    @Test @EnabledOnOs(OS.WINDOWS)
    void childUsesOneAllowedCpuBeforeAnyRequestAndParentIsUnchanged() throws Exception {
        long allowed = WindowsCpuAffinity.current();
        assumeTrue(Long.bitCount(allowed) > 1);
        long one = Long.lowestOneBit(allowed);
        try (var service = new LoginWorkerProcess(1, one)) {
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
