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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Phaser;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** 每世界同一时刻只派发一轮，跨世界共用后台存档额度。显式交易和离线保存不等待后台名额。 */
@Slf4j
public class CharacterAutosaverTask extends BaseTask {
    private static final CharacterSavePacer PACER = new CharacterSavePacer();
    private static final ReentrantLock SHARED_STATE_LOCK = new ReentrantLock(true);

    private final Consumer<Character> prepare;
    private final Predicate<Character> save;
    private final Runnable saveSharedState;
    private final CountDownLatch stop = new CountDownLatch(1);
    private volatile CountDownLatch finished = new CountDownLatch(0);

    public CharacterAutosaverTask(World world) {
        this(world, ReincarnationSupport::refresh, Character::saveIncremental, CharacterAutosaverTask::saveSharedState);
    }

    CharacterAutosaverTask(World world, Predicate<Character> save, Runnable saveSharedState) {
        this(world, ignored -> {}, save, saveSharedState);
    }

    CharacterAutosaverTask(World world, Consumer<Character> prepare, Predicate<Character> save,
                           Runnable saveSharedState) {
        super(world);
        this.prepare = prepare;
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

    private boolean stopping() {
        return stop.getCount() == 0;
    }

    private void savePlayers(PlayerStorage storage, List<Character> players, AtomicInteger cursor,
                             AtomicInteger saved, AtomicInteger failed) throws InterruptedException {
        while (!stopping()) {
            int index = cursor.getAndIncrement();
            if (index >= players.size()) return;
            Character chr = players.get(index);
            if (chr == null) continue;
            try {
                while (!stopping() && chr.isLoggedIn() && storage.getCharacterById(chr.getId()) == chr) {
                    boolean full = chr.nextAutosaveIsFull();
                    boolean warmup = !full && chr.nextAutosaveNeedsContainerBaseline();
                    // 工作线程到达后才计放行时间，避免线程调度停顿后积攒一批待执行任务。
                    try (var slot = PACER.acquire(full, warmup, this::stopping)) {
                        if (slot == null || stopping()) return;
                        if (storage.getCharacterById(chr.getId()) != chr || !chr.isLoggedIn()) break;
                        prepare.accept(chr);
                        // 角色保存入口本就持此锁。绝不持锁等待节流器或刷新轮回技能。
                        synchronized (chr) {
                            if (stopping()) return;
                            // 刷新或等角色锁时同 ID 可能已重登。仅短暂借读锁，不跨存档持有。
                            if (!chr.isLoggedIn() || storage.getCharacterById(chr.getId()) != chr) break;
                            // 等待时手动存档可能丢失提交回执。基线失效必须重新申请全量名额。
                            if (!full && chr.nextAutosaveIsFull()) continue;
                            // 等待期间完成强制存档时，普通增量名额不能直接用于容器重写。
                            if (!full && !warmup && chr.nextAutosaveNeedsContainerBaseline()) continue;
                            if (save.test(chr)) saved.incrementAndGet();
                            else failed.incrementAndGet();
                        }
                    }
                    break;
                }
            } catch (RuntimeException failure) {
                failed.incrementAndGet();
                log.error(I18nUtil.getLogMessage("CharacterAutosaverTask.failed"), wserv.getId(), failure);
            }
        }
    }

    private void round() throws InterruptedException {
        long start = System.nanoTime();
        var saved = new AtomicInteger();
        var failed = new AtomicInteger();
        PlayerStorage storage = wserv.getPlayerStorage();
        var players = new ArrayList<>(storage.getAllCharacters());
        var cursor = new AtomicInteger();
        var running = new Phaser(1);
        try {
            try {
                // 每世界仅有固定数量的消费者，不为全部在线角色预建任务或预留数据库连接。
                int workers = Math.min(CharacterSavePacer.MAX_IN_FLIGHT, players.size());
                for (int i = 0; i < workers && !stopping(); i++) {
                    running.register();
                    try {
                        // JDK 21 在 synchronized(chr) 内等待 JDBC 时会固定虚拟线程的载体。
                        // 使用本轮有界的独立消费者，避免占满登录和业务虚拟线程使用的调度器。
                        Thread.ofPlatform().daemon().name("character-autosave").start(() -> {
                            try {
                                savePlayers(storage, players, cursor, saved, failed);
                            } catch (InterruptedException interrupted) {
                                Thread.currentThread().interrupt();
                                log.error(I18nUtil.getLogMessage("CharacterAutosaverTask.failed"), wserv.getId(), interrupted);
                            } finally {
                                running.arriveAndDeregister();
                            }
                        });
                    } catch (RuntimeException | Error failure) {
                        running.arriveAndDeregister();
                        throw failure;
                    }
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
