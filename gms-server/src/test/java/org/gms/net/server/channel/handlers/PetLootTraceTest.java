package org.gms.net.server.channel.handlers;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PetLootTraceTest {
    @Test
    void onlySelectedCharacterAndOnlyWhileFresh(@TempDir Path root) throws IOException {
        Path config = root.resolve("selector.properties");
        assertFalse(new PetLootTrace(config).acquire(71, System.currentTimeMillis()));
        for (String invalid : new String[]{"", "*", "-1", "0", "2147483648", "71".repeat(600)}) {
            Files.writeString(config, "characterId=" + invalid);
            assertFalse(new PetLootTrace(config).acquire(71, Files.getLastModifiedTime(config).toMillis()));
        }
        Files.writeString(config, "characterId=71\n");
        long now = Files.getLastModifiedTime(config).toMillis();
        PetLootTrace trace = new PetLootTrace(config);
        assertFalse(trace.acquire(72, now));
        assertTrue(trace.acquire(71, now));
        assertFalse(trace.acquire(71, now + Duration.ofHours(3).toMillis()));
        PetLootTrace removed = new PetLootTrace(config);
        assertTrue(removed.acquire(71, now));
        Files.delete(config);
        assertFalse(removed.acquire(71, now + 1_000));
    }

    @Test
    void capsBothMinuteAndProcess(@TempDir Path root) throws IOException {
        Path config = Files.writeString(root.resolve("quota.properties"), "characterId=71\n");
        long now = Files.getLastModifiedTime(config).toMillis();
        PetLootTrace trace = new PetLootTrace(config);
        for (int minute = 0; minute < 33; ++minute) {
            for (int i = 0; i < 600; ++i) assertTrue(trace.acquire(71, now));
            assertFalse(trace.acquire(71, now));
            now += 60_000;
        }
        for (int i = 0; i < 200; ++i) assertTrue(trace.acquire(71, now));
        assertFalse(trace.acquire(71, now));
        assertFalse(trace.acquire(71, now + 60_000));
    }
}
