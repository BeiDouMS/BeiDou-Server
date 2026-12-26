package org.gms.net.server.coordinator.session;

import org.gms.net.server.Server;

import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

class HostHwidCache {
    private final ConcurrentHashMap<String, HostHwid> entries = new ConcurrentHashMap<>();
    private final LongSupplier clock;

    HostHwidCache() {
        this(() -> Server.getInstance().getCurrentTime());
    }

    HostHwidCache(LongSupplier clock) {
        this.clock = clock;
    }

    void clearExpired() {
        purgeExpired();
        SessionDAO.deleteExpiredHwidAccounts();
    }

    void purgeExpired() {
        long now = clock.getAsLong();
        entries.forEach((host, entry) -> {
            if (entry.expiry().toEpochMilli() <= now) entries.remove(host, entry);
        });
    }

    void addEntry(String remoteHost, Hwid hwid) {
        entries.put(remoteHost, HostHwid.createWithDefaultExpiry(hwid, Instant.ofEpochMilli(clock.getAsLong())));
    }

    HostHwid getEntry(String remoteHost) {
        HostHwid current;
        while ((current = entries.get(remoteHost)) != null) {
            if (current.expiry().toEpochMilli() > clock.getAsLong()) return current;
            // 清理过程中登录线程可能已写入新条目，只能删除刚才观察到的旧值。
            if (entries.remove(remoteHost, current)) return null;
        }
        return null;
    }

    void removeMatching(String remoteHost, Hwid hwid) {
        entries.computeIfPresent(remoteHost, (host, value) -> value.hwid().equals(hwid) ? null : value);
    }

    Hwid removeEntryAndGetItsHwid(String remoteHost) {
        HostHwid removed = entries.remove(remoteHost);
        return removed != null && removed.expiry().toEpochMilli() > clock.getAsLong() ? removed.hwid() : null;
    }

    Hwid getEntryHwid(String remoteHost) {
        HostHwid current = getEntry(remoteHost);
        return current == null ? null : current.hwid();
    }
}
