package org.gms.net.server.coordinator.session;

import org.junit.jupiter.api.Test;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.*;

class HostHwidCacheTest {
    @Test void expiryAppliesToReadsAndRemovalsBeforeSweep() {
        var clock = new AtomicLong();
        var cache = new HostHwidCache(clock::get);
        var old = new Hwid("ABCDEF00");
        cache.addEntry("host1", old);
        cache.addEntry("host2", old);
        cache.addEntry("host3", old);
        clock.set(TimeUnit.DAYS.toMillis(7) - 1);
        assertEquals(old, cache.getEntryHwid("host1"));
        var fresh = new Hwid("ABCDEF01");
        cache.addEntry("host3", fresh);
        clock.incrementAndGet();
        assertNull(cache.getEntryHwid("host1"));
        assertNull(cache.removeEntryAndGetItsHwid("host2"));
        cache.purgeExpired();
        assertEquals(fresh, cache.removeEntryAndGetItsHwid("host3"));
        assertNull(cache.getEntry("host3"));
    }
}
