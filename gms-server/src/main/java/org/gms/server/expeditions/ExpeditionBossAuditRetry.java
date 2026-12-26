/*
 * BeiDou-Server — 远征击杀快照的本地恢复队列
 * Copyright (C) 2026 BeiDou-Server contributors
 * AGPL-3.0
 */
package org.gms.server.expeditions;

import com.alibaba.fastjson2.JSON;
import lombok.extern.slf4j.Slf4j;
import org.gms.server.expeditions.ExpeditionBossAuditStore.AuditRow;
import org.gms.util.I18nUtil;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.util.Comparator;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/**
 * 仅保存已确认通关的快照。队列按连接目标分区，同库的频道共享，离线也可计算分区。
 * 首写和补账共用 writeOnce；后台任务不持有角色/远征对象，不能发奖或播报。
 */
@Slf4j
@Component
final class ExpeditionBossAuditRetry implements DisposableBean {
    private final Path directory;
    private final Predicate<AuditRow> writer;
    private ScheduledExecutorService executor;

    @Autowired
    ExpeditionBossAuditRetry(Environment environment) {
        this(destination(Path.of("logs", "expedition-kill-pending", "v1"),
                environment.getProperty("mybatis-flex.datasource.mysql.url")), ExpeditionBossAuditStore::writeOnce);
    }

    // 与 ServerApplication.initDb 一致，使用 Spring 已解析的目标，绝不把账号、参数或原连接串落盘或写日志。
    // 不能识别目标时只允许同步写库，不能把不同库的记录放入一个公共备用目录。
    static Path destination(Path base, String jdbc) {
        if (jdbc == null || !jdbc.startsWith("jdbc:mysql://")) return null;
        try {
            URI uri = URI.create(jdbc.substring(5).split("[?#]", 2)[0]);
            String catalog = uri.getRawPath();
            if (uri.getHost() == null || catalog == null || catalog.length() < 2 || catalog.indexOf('/', 1) >= 0)
                return null;
            int port = uri.getPort() == -1 ? 3306 : uri.getPort();
            if (port < 1 || port > 65535) return null;
            String target = uri.getHost().toLowerCase(Locale.ROOT) + ":" + port + catalog;
            return base.resolve(UUID.nameUUIDFromBytes(target.getBytes(StandardCharsets.UTF_8)).toString());
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    ExpeditionBossAuditRetry(Path directory, Predicate<AuditRow> writer) {
        this.directory = directory;
        this.writer = writer;
    }

    @EventListener(ApplicationReadyEvent.class)
    public synchronized void start() {
        if (executor != null) return;
        if (directory == null) {
            warn(null, new IllegalStateException("mybatis-flex.datasource.mysql.url"));
            return;
        }
        executor = Executors.newSingleThreadScheduledExecutor(
                Thread.ofPlatform().name("expedition-kill-retry").daemon().factory());
        // 留出首写时间，服务恢复时无需等待任何玩家上线或下一场击杀。
        executor.scheduleWithFixedDelay(() -> replay(System.currentTimeMillis() - 30_000), 1, 30, TimeUnit.SECONDS);
    }

    @Override public synchronized void destroy() {
        if (executor != null) executor.shutdownNow();
    }

    boolean save(AuditRow row) {
        if (directory == null) return writer.test(row);
        Path pending = null;
        try {
            pending = record(row);
        } catch (IOException | RuntimeException failure) {
            // 本地存储失败时仍尝试直接写库；两者均失败则交还现有结算逻辑保留快照。
            warn(row, failure);
        }
        boolean inserted = writer.test(row);
        if (pending != null) {
            try {
                Files.deleteIfExists(pending);
            } catch (IOException | RuntimeException failure) {
                // 已确认提交；留下的文件下次会仅核对，无需再发一次通知。
                warn(row, failure);
            }
        }
        return inserted;
    }

    private Path record(AuditRow row) throws IOException {
        byte[] data = JSON.toJSONBytes(row);
        Files.createDirectories(directory);
        Path target = directory.resolve(filename(data));
        Path stage = Files.createTempFile(directory, "kill-", ".tmp");
        try {
            Files.write(stage, data, StandardOpenOption.WRITE, StandardOpenOption.SYNC);
            return Files.move(stage, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(stage);
        }
    }

    private static String filename(byte[] data) {
        return UUID.nameUUIDFromBytes(data) + ".json";
    }

    void replay(long before) {
        if (directory == null) return;
        try {
            if (Files.notExists(directory)) return;
            try (var files = Files.find(directory, 1, (file, attrs) -> attrs.isRegularFile()
                    && file.getFileName().toString().endsWith(".json") && attrs.lastModifiedTime().toMillis() <= before)) {
                for (Path file : files.sorted(Comparator.comparingLong(path -> path.toFile().lastModified()))
                        .limit(32).toList()) {
                    if (Thread.currentThread().isInterrupted()) break;
                    recover(file);
                }
            }
        } catch (IOException | RuntimeException failure) {
            warn(null, failure);
        }
    }

    private void recover(Path file) {
        AuditRow row = null;
        try {
            byte[] data = Files.readAllBytes(file);
            try {
                if (!filename(data).equals(file.getFileName().toString())) throw new IllegalArgumentException();
                row = JSON.parseObject(data, AuditRow.class);
                if (row == null || row.expeditionType() == null || row.bossMobId() <= 0
                        || row.startAt() <= 0 || row.killAt() < row.startAt()) throw new IllegalArgumentException();
            } catch (RuntimeException invalid) {
                Files.move(file, file.resolveSibling(file.getFileName() + ".bad-" + UUID.randomUUID()));
                warn(row, invalid);
                return;
            }
            writer.test(row);
            Files.deleteIfExists(file);
        } catch (IOException | RuntimeException failure) {
            // 失败项排到队尾，避免一个异常数据批次长期阻塞后续记录。
            try {
                if (Files.exists(file)) Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis()));
            } catch (IOException | RuntimeException touch) {
                failure.addSuppressed(touch);
            }
            warn(row, failure);
        }
    }

    private static void warn(AuditRow row, Exception failure) {
        log.warn(I18nUtil.getLogMessage("Expedition.kill.audit.fail",
                row == null ? "retry" : row.expeditionType(), row == null ? 0 : row.bossMobId(),
                failure.toString()), failure);
    }
}
