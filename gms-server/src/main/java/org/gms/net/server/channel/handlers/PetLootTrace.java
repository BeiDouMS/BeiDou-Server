package org.gms.net.server.channel.handlers;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Properties;

/**
 * 仅供本地联调。只读 JVM 指定的文件或工作目录 conf/pet-loot-trace.properties。
 * 只认一个正整数 characterId，不支持通配。文件缺失、损坏或超过三小时均关闭。
 * 配置不入库，角色编号只用于筛选，不写入记录。
 */
final class PetLootTrace {
    private static final long LIFETIME_MS = Duration.ofHours(3).toMillis();
    private static final int MAX_PER_MINUTE = 600;
    private static final int MAX_TOTAL = 20_000;
    private final Path file;
    private volatile long nextCheck;
    private volatile int selected;
    private long minute;
    private int minuteCount;
    private int total;

    PetLootTrace(Path file) {
        this.file = file;
    }

    static PetLootTrace local() {
        try {
            return new PetLootTrace(Path.of(System.getProperty("maple.petLoot.traceFile",
                    "conf/pet-loot-trace.properties")));
        } catch (IllegalArgumentException | SecurityException invalid) {
            return new PetLootTrace(null);
        }
    }

    boolean acquire(int characterId, long now) {
        if (file == null || characterId <= 0) return false;
        if (now >= nextCheck) refresh(now);
        if (characterId != selected) return false;
        synchronized (this) {
            if (characterId != selected || total >= MAX_TOTAL) return false;
            if (minute != now / 60_000L) {
                minute = now / 60_000L;
                minuteCount = 0;
            }
            if (minuteCount >= MAX_PER_MINUTE) return false;
            minuteCount++;
            total++;
            return true;
        }
    }

    private synchronized void refresh(long now) {
        if (now < nextCheck) return;
        selected = readSelection(now);
        nextCheck = now + 1_000L;
    }

    private int readSelection(long now) {
        try {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > 1024) return 0;
            long age = now - Files.getLastModifiedTime(file).toMillis();
            if (age < 0 || age >= LIFETIME_MS) return 0;
            Properties values = new Properties();
            try (var stream = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
                values.load(stream);
            }
            return Integer.parseInt(values.getProperty("characterId", "").trim());
        } catch (IOException | IllegalArgumentException | SecurityException invalid) {
            return 0;
        }
    }
}
