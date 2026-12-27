package org.gms.server.events.gm;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class EventCapacityTest {
    @Test void concurrentTicketsHaveOneOwnerAndCannotRefundANewSession() throws Exception {
        Event event = new Event(109080000, 1);
        var start = new CountDownLatch(1);
        var winners = new AtomicInteger();
        var owner = new AtomicInteger();
        try (var pool = Executors.newFixedThreadPool(8)) {
            for (int i=1; i<=64; i++) {
                int id = i;
                pool.submit(() -> {
                    start.await();
                    if (event.reserve(id) >= 0) {
                        winners.incrementAndGet();
                        owner.set(id);
                    }
                    return null;
                });
            }
            start.countDown();
            pool.shutdown();
            assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        }
        assertEquals(1, winners.get());
        assertEquals(0, event.getLimit());
        assertTrue(event.contains(owner.get()));
        assertFalse(new Event(event.getMapId(), 5).release(owner.get()));
        assertTrue(event.release(owner.get()));
        assertFalse(event.release(owner.get()));
        assertEquals(1, event.getLimit());
    }

    @Test void repeatedRegistrationDoesNotConsumeAnotherSeat() {
        Event e = new Event(109060001, 2);
        assertEquals(1, e.reserve(7));
        assertEquals(-1, e.reserve(7));
        assertEquals(0, e.reserve(8));
        assertEquals(-1, e.reserve(9));
        assertFalse(e.release(9));
        assertEquals(0, e.getLimit());
    }
}
