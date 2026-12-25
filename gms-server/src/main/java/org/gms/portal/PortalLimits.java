package org.gms.portal;

import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.gms.portal.PortalErrors.reject;

/** 限制单实例突发流量。只使用容器解析的来源地址，不信任客户端自行传入的转发头。 */
@Component
public class PortalLimits {
    private static final int MAX_KEYS = 32768;
    private static final long WINDOW = TimeUnit.MINUTES.toNanos(1);
    private final Map<String, Window> windows = new HashMap<>();
    private long lastCleanup = System.nanoTime();

    public synchronized void check(String key, int limit) {
        long now = System.nanoTime();
        if (now - lastCleanup >= WINDOW) {
            windows.values().removeIf(window -> now - window.start >= WINDOW);
            lastCleanup = now;
        }
        Window window = windows.get(key);
        if (window == null && windows.size() >= MAX_KEYS) throw reject(429, "rate");
        if (window == null || now - window.start >= WINDOW) {
            window = new Window(now);
            windows.put(key, window);
        }
        if (window.count >= limit) throw reject(429, "rate");
        window.count++;
    }

    private static final class Window {
        final long start;
        int count;
        Window(long start) { this.start = start; }
    }
}
