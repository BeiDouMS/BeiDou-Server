package org.gms.net.server.coordinator.session;

import java.time.Instant;

import static java.util.concurrent.TimeUnit.DAYS;

record HostHwid(Hwid hwid, Instant expiry) {
    static HostHwid createWithDefaultExpiry(Hwid hwid, Instant now) {
        return new HostHwid(hwid, now.plusMillis(DAYS.toMillis(7)));
    }
}
