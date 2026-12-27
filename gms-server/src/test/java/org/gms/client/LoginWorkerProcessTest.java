package org.gms.client;

import org.gms.util.BCrypt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.util.ArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(40)
class LoginWorkerProcessTest {
    private static final long LIMIT = TimeUnit.SECONDS.toNanos(15);

    @Test void separateBudgetNeverExpandsAnOperatorLimit() throws Exception {
        assertEquals(20, LoginVerification.budget(true, 24, 0, 0));
        assertEquals(6, LoginVerification.budget(true, 24, 20, 6));
        assertEquals(1, LoginVerification.budget(true, 1, 0, 0));
        assertEquals(20, LoginVerification.budget(true, 18, 20, 0));
        assertEquals(16, LoginVerification.budget(false, 18, 20, 0));
        assertEquals(20, LoginVerification.budget(true, 128, 100, 0));
        var env = LoginWorkerProcess.builder(2).environment();
        assertTrue(env.keySet().stream().noneMatch(key -> key.startsWith("BD_") || key.contains("MYSQL")
                || key.contains("JAVA") || key.contains("SPRING")));
    }

    @Test void concurrentResultsStayWithTheirRequestAndBadDataDoesNotPass() throws Exception {
        var worker = new LoginWorkerProcess(4);
        long pid;
        try (worker; var calls = Executors.newFixedThreadPool(4)) {
            assertThrows(IOException.class, () -> worker.check("", "", 0));
            assertEquals(0, worker.starts());
            var jobs = new ArrayList<Future<Boolean>>();
            for (int i = 0; i < 16; i++) {
                int n = i;
                jobs.add(calls.submit(() -> {
                    String input = "fixture-测试-" + n;
                    String encoded = BCrypt.hashpw(input, BCrypt.gensalt(n % 4 == 0 ? 6 : 4));
                    return worker.check(n % 2 == 0 ? input : input + "x", encoded, LIMIT).matched();
                }));
            }
            for (int i = 0; i < jobs.size(); i++) assertEquals(i % 2 == 0, jobs.get(i).get());
            pid = worker.pid();
            assertTrue(pid > 0 && pid != ProcessHandle.current().pid());
            assertEquals(1, worker.starts());
            assertEquals(16, worker.replies());
            var checks = new java.util.concurrent.atomic.AtomicInteger();
            assertThrows(IOException.class,
                    () -> worker.check("x", "bad", LIMIT, () -> checks.incrementAndGet() > 1));
            assertEquals(16, worker.replies());
            assertThrows(IOException.class, () -> worker.check("x".repeat(4097), "", LIMIT));
            assertThrows(java.util.concurrent.ExecutionException.class, () -> worker.check("x", "bad", LIMIT));
            assertEquals(pid, worker.pid());
        }
        assertThrows(IOException.class, () -> worker.check("x", "", LIMIT));
        var process = ProcessHandle.of(pid);
        if (process.isPresent()) process.get().onExit().get(5, TimeUnit.SECONDS);
    }

    @Test void stoppingDuringSubmissionDoesNotLeaveAnAcceptedReply() throws Exception {
        var worker = new LoginWorkerProcess(1);
        try (worker) {
            String sample = "shutdown-fixture";
            String encoded = BCrypt.hashpw(sample, BCrypt.gensalt(4));
            assertTrue(worker.check(sample, encoded, LIMIT).matched());
            var checks = new java.util.concurrent.atomic.AtomicInteger();
            assertThrows(java.util.concurrent.RejectedExecutionException.class, () -> worker.check(sample, encoded, LIMIT, () -> {
                if (checks.incrementAndGet() == 2) worker.close();
                return false;
            }));
            assertEquals(1, worker.replies());
            assertThrows(IOException.class, () -> worker.check(sample, encoded, LIMIT));
        }
    }

    @Test void childExitCannotSatisfyAnotherGeneration() throws Exception {
        String sample = "pending-fixture";
        String hash = BCrypt.hashpw(sample, BCrypt.gensalt(4));
        try (var worker = new LoginWorkerProcess(1)) {
            assertTrue(worker.check(sample, hash, LIMIT).matched());
            var old = ProcessHandle.of(worker.pid()).orElseThrow();
            assertEquals(ProcessHandle.current(), old.parent().orElseThrow());
            assertTrue(old.destroyForcibly());
            old.onExit().get(5, TimeUnit.SECONDS);
            Thread.sleep(2100);
            assertFalse(worker.check("other", hash, LIMIT).matched());
            assertEquals(2, worker.starts());
            assertEquals(2, worker.replies());
        }
    }
}
