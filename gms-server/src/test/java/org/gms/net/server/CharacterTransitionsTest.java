package org.gms.net.server;

import org.gms.net.server.coordinator.session.Hwid;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class CharacterTransitionsTest {
    private final CharacterTransitions pending = new CharacterTransitions();
    private final Hwid a = new Hwid("00000001");
    private final Hwid b = new Hwid("00000002");

    @Test void sharedAddressAndSharedDeviceCanEnterInReverseOrder() {
        pending.register(11, 1, "host", a, 100);
        pending.register(12, 2, "host", a, 101);
        pending.register(13, 3, "host", b, 102);
        assertNull(pending.take(13, "other", true, 103));
        assertNull(pending.take(14, "host", true, 103));
        assertEquals(b, pending.take(13, "host", true, 103).hwid());
        assertEquals(2, pending.take(12, "host", true, 104).accountId());
        assertTrue(pending.contains(1, "host", 105));
        assertFalse(pending.contains(2, "host", 105));
        assertEquals(1, pending.take(11, "host", true, 106).accountId());
        assertNull(pending.take(11, "host", true, 107));
    }

    @Test void expiredAndReplacedEntriesAreNeverReturned() {
        pending.register(11, 1, "host", a, 100);
        pending.register(11, 1, "new", b, 200);
        assertNull(pending.take(11, "host", true, 210));
        assertEquals(b, pending.take(11, "new", true, 211).hwid());
        pending.register(12, 2, "host", a, 300);
        assertFalse(pending.contains(2, "host", 30301));
        assertNull(pending.take(12, "host", false, 30301));
    }

    @Test void switchingCharactersSupersedesOnlyThePreviousRequestOfThatAccount() {
        pending.register(11, 1, "host", a, 100);
        pending.register(12, 2, "host", a, 101);
        pending.register(13, 1, "host", a, 102);
        assertNull(pending.take(11, "host", true, 103));
        assertEquals(1, pending.take(13, "host", true, 103).accountId());
        assertEquals(2, pending.take(12, "host", true, 103).accountId());
    }

    @Test void concurrentDeliveryHasOnlyOneWinner() throws Exception {
        pending.register(11, 1, "host", a, 0);
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var attempts = pool.invokeAll(Collections.nCopies(2, () -> {
                barrier.await(5, TimeUnit.SECONDS);
                return pending.take(11, "host", true, 1);
            }));
            assertNotEquals(attempts.getFirst().get() == null, attempts.getLast().get() == null);
        }
    }
}
