/*
    This file is part of the HeavenMS MapleStory Server
    Copyleft (L) 2016 - 2019 RonanLana

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as
    published by the Free Software Foundation version 3 as published by
    the Free Software Foundation. You may not use, modify or distribute
    this program under any other version of the GNU Affero General Public
    License.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/
package org.gms.net.server.task;

import lombok.extern.slf4j.Slf4j;
import org.gms.client.Character;
import org.gms.config.GameConfig;
import org.gms.constants.game.GameConstants;
import org.gms.manager.ServerManager;
import org.gms.net.server.PlayerStorage;
import org.gms.net.server.Server;
import org.gms.net.server.world.World;
import org.gms.reincarnation.ReincarnationSupport;
import org.gms.service.HpMpAlertService;
import org.gms.util.I18nUtil;
import org.gms.util.Pair;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Phaser;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Predicate;

/** 每世界同一时刻只派发一轮，跨世界共用后台存档额度。显式交易和离线保存不等待后台名额。 */
@Slf4j
public class CharacterAutosaverTask extends BaseTask {
    static final int MAX_IN_FLIGHT = 4;
    private static final Semaphore PERMITS = new Semaphore(MAX_IN_FLIGHT, true);
    private static final ReentrantLock SHARED_STATE_LOCK = new ReentrantLock(true);

    private final Predicate<Character> save;
    private final Runnable saveSharedState;
    private final CountDownLatch stop = new CountDownLatch(1);
    private volatile CountDownLatch finished = new CountDownLatch(0);

    public CharacterAutosaverTask(World world) {
        this(world, chr -> {
            ReincarnationSupport.refresh(chr);
            return chr.saveIncremental();
        }, CharacterAutosaverTask::saveSharedState);
    }

    CharacterAutosaverTask(World world, Predicate<Character> save, Runnable saveSharedState) {
        super(world);
        this.save = save;
        this.saveSharedState = saveSharedState;
    }

    @Override
    public void run() {
        if (!GameConfig.getServerBoolean("use_autosave")) return;
        synchronized (this) {
            if (stop.getCount() == 0 || finished.getCount() != 0) return;
            var done = new CountDownLatch(1);
            finished = done;
            try {
                Thread.ofVirtual().name("character-autosave-world-" + wserv.getId()).start(() -> {
                    try {
                        round();
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        log.error(I18nUtil.getLogMessage("CharacterAutosaverTask.failed"), wserv.getId(), interrupted);
                    } catch (RuntimeException failure) {
                        log.error(I18nUtil.getLogMessage("CharacterAutosaverTask.failed"), wserv.getId(), failure);
                    } finally {
                        done.countDown();
                    }
                });
            } catch (RuntimeException | Error failure) {
                done.countDown();
                throw failure;
            }
        }
    }

    // 千人时每 60ms 一人。按实际派发时刻拉开间隔，阻塞恢复后不会集中补发。
    static long intervalNanos(int count) {
        return count <= 0 ? 0 : Math.min(TimeUnit.MILLISECONDS.toNanos(60), TimeUnit.MINUTES.toNanos(1) / count);
    }

    private boolean acquirePermit() throws InterruptedException {
        while (stop.getCount() != 0) {
            if (PERMITS.tryAcquire(100, TimeUnit.MILLISECONDS)) return true;
        }
        return false;
    }

    private void round() throws InterruptedException {
        long start = System.nanoTime();
        var saved = new AtomicInteger();
        var failed = new AtomicInteger();
        PlayerStorage storage = wserv.getPlayerStorage();
        var players = storage.getAllCharacters();
        var running = new Phaser(1);
        long interval = intervalNanos(players.size());
        try {
            try {
                for (Character chr : players) {
                    if (stop.getCount() == 0) break;
                    if (chr == null || !chr.isLoggedIn()) continue;
                    // 只在拿到名额后才派发，慢库不会堆积大量待入库任务或连接。
                    if (!acquirePermit()) break;
                    running.register();
                    try {
                        Thread.ofVirtual().name("character-autosave").start(() -> {
                            try {
                                if (stop.getCount() != 0 && storage.getCharacterById(chr.getId()) == chr
                                        && chr.isLoggedIn()) {
                                    if (save.test(chr)) saved.incrementAndGet();
                                    else failed.incrementAndGet();
                                }
                            } catch (RuntimeException failure) {
                                failed.incrementAndGet();
                                log.error(I18nUtil.getLogMessage("CharacterAutosaverTask.failed"), wserv.getId(), failure);
                            } finally {
                                PERMITS.release();
                                running.arriveAndDeregister();
                            }
                        });
                    } catch (RuntimeException | Error failure) {
                        PERMITS.release();
                        running.arriveAndDeregister();
                        throw failure;
                    }
                    if (stop.await(interval, TimeUnit.NANOSECONDS)) break;
                }
            } finally {
                // 先等已开始的同步存档结束，不中断正在提交的 JDBC 事务。
                running.arriveAndAwaitAdvance();
            }
            while (stop.getCount() != 0) {
                if (!SHARED_STATE_LOCK.tryLock(100, TimeUnit.MILLISECONDS)) continue;
                try {
                    if (stop.getCount() != 0) saveSharedState.run();
                } finally {
                    SHARED_STATE_LOCK.unlock();
                }
                break;
            }
        } finally {
            log.info(I18nUtil.getLogMessage("CharacterAutosaverTask.done"), wserv.getId(), players.size(),
                    saved.get(), failed.get(), TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
        }
    }

    boolean awaitIdle(long timeout, TimeUnit unit) throws InterruptedException {
        return finished.await(timeout, unit);
    }

    /** 关闭派发并等待当前轮退出。超时时交由上层保留世界及资源，后续可重试。 */
    public void stopAndAwait() {
        stopAndAwait(60, TimeUnit.SECONDS);
    }

    void stopAndAwait(long timeout, TimeUnit unit) {
        synchronized (this) {
            stop.countDown();
        }
        try {
            if (!awaitIdle(timeout, unit)) {
                throw new IllegalStateException(I18nUtil.getLogMessage("CharacterAutosaverTask.timeout", wserv.getId()));
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(I18nUtil.getLogMessage("CharacterAutosaverTask.timeout", wserv.getId()), interrupted);
        }
    }

    private static void saveSharedState() {
        HpMpAlertService hpMpAlertService = ServerManager.getApplicationContext().getBean(HpMpAlertService.class);
        hpMpAlertService.saveAll();
        if (Server.getInstance().isNextTime()) {
            Pair<byte[], byte[]> pair = GameConstants.getEnc();
            log.warn(new String(pair.getLeft(), StandardCharsets.UTF_8));
            log.warn(new String(pair.getRight(), StandardCharsets.UTF_8));
        }
    }

}
