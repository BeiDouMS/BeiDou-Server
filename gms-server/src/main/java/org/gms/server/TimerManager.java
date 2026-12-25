/*
	This file is part of the OdinMS Maple Story Server
    Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
		       Matthias Butz <matze@odinms.de>
		       Jan Christian Meyer <vimes@odinms.de>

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
package org.gms.server;

import lombok.Getter;
import org.gms.net.server.Server;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.management.MBeanServer;
import javax.management.ObjectName;
import java.lang.management.ManagementFactory;
import java.util.Objects;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;

import static java.util.concurrent.TimeUnit.MILLISECONDS;

public class TimerManager implements TimerManagerMBean {
    private static final Logger log = LoggerFactory.getLogger(TimerManager.class);
    @Getter
    private static final TimerManager instance = new TimerManager();

    private final int timerThreads;
    private final int saveThreads;
    private final ThreadLocal<ScheduledThreadPoolExecutor> workerPool = new ThreadLocal<>();
    private volatile Pools pools;

    private record Pools(ScheduledThreadPoolExecutor timers, ScheduledThreadPoolExecutor saves) {
    }

    private TimerManager() {
        this(Math.clamp(Runtime.getRuntime().availableProcessors(), 4, 8),
                Math.clamp(Runtime.getRuntime().availableProcessors() / 4, 1, 2));
        MBeanServer mBeanServer = ManagementFactory.getPlatformMBeanServer();
        try {
            mBeanServer.registerMBean(this, new ObjectName("server:type=TimerManger"));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    TimerManager(int timerThreads, int saveThreads) {
        if (timerThreads < 1 || saveThreads < 1) {
            throw new IllegalArgumentException();
        }
        this.timerThreads = timerThreads;
        this.saveThreads = saveThreads;
    }

    private ScheduledThreadPoolExecutor createPool(int threads, String prefix) {
        ScheduledThreadPoolExecutor pool = new ScheduledThreadPoolExecutor(threads);
        ThreadFactory factory = Thread.ofPlatform().name(prefix, 1).inheritInheritableThreadLocals(false).factory();
        pool.setThreadFactory(task -> factory.newThread(() -> {
            workerPool.set(pool);
            try {
                task.run();
            } finally {
                workerPool.remove();
            }
        }));
        pool.setContinueExistingPeriodicTasksAfterShutdownPolicy(false);
        pool.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        pool.setRemoveOnCancelPolicy(true);
        return pool;
    }

    public synchronized void start() {
        if (!isShutdown()) {
            return;
        }
        pools = new Pools(createPool(timerThreads, "TimerManager-Worker-"),
                createPool(saveThreads, "TimerManager-Save-"));
    }

    public synchronized void stop() {
        if (isShutdown()) {
            return;
        }
        shutdown(pools.timers());
        shutdown(pools.saves());
    }

    private void shutdown(ScheduledThreadPoolExecutor pool) {
        Iterable<Runnable> remaining;
        if (workerPool.get() == pool) {
            // GM 延时重启会在当前定时线程内 stop 后执行 Server.init，不能中断自己。
            workerPool.remove();
            pool.shutdown();
            // shutdown 仍允许到期但尚未出队的单次任务执行，重启不能带走这些旧回调。
            remaining = pool.getQueue();
        } else {
            remaining = pool.shutdownNow();
        }
        // shutdownNow 只移出队列，必须显式取消，否则持有 Future 的调用方可能一直等待。
        for (Runnable pending : remaining) {
            if (pending instanceof Future<?> future) {
                future.cancel(false);
            }
        }
    }

    private Pools activePools() {
        Pools current = pools;
        ScheduledThreadPoolExecutor caller = workerPool.get();
        // 重启之前尚未退出的旧任务不可将后续回调投递给新一代线程池。
        if (current == null || current.timers().isShutdown() || (caller != null && caller.isShutdown())) {
            throw new RejectedExecutionException();
        }
        return current;
    }

    public Runnable purge() {
        // 取消时即移出队列，避免定期遍历所有地图计时器，保留原有时钟校准。
        return () -> Server.getInstance().forceUpdateCurrentTime();
    }

    public ScheduledFuture<?> register(Runnable r, long repeatTime, long delay) {
        return activePools().timers().scheduleAtFixedRate(guard(r), delay, repeatTime, MILLISECONDS);
    }

    public ScheduledFuture<?> register(Runnable r, long repeatTime) {
        return register(r, repeatTime, 0);
    }

    /**
     * 角色存档单独限流，避免慢数据库占满游戏定时线程。
     * 固定延迟从上一轮执行结束起算，超期不会连续追赶写库。
     */
    public ScheduledFuture<?> registerWithFixedDelay(Runnable r, long repeatTime, long delay) {
        return activePools().saves().scheduleWithFixedDelay(guard(r), delay, repeatTime, MILLISECONDS);
    }

    public ScheduledFuture<?> update(ScheduledFuture<?> sf, Runnable r, long repeatTime) {
        stop(sf);
        return register(r, repeatTime);
    }

    public void stop(ScheduledFuture<?> sf) {
        if (sf != null) {
            sf.cancel(false);
        }
    }

    public ScheduledFuture<?> schedule(Runnable r, long delay) {
        return activePools().timers().schedule(guard(r), delay, MILLISECONDS);
    }

    public ScheduledFuture<?> scheduleAtTimestamp(Runnable r, long timestamp) {
        return schedule(r, timestamp - System.currentTimeMillis());
    }

    @Override
    public long getActiveCount() {
        Pools current = pools;
        return current == null ? 0 : current.timers().getActiveCount() + current.saves().getActiveCount();
    }

    @Override
    public long getCompletedTaskCount() {
        Pools current = pools;
        return current == null ? 0 : current.timers().getCompletedTaskCount() + current.saves().getCompletedTaskCount();
    }

    @Override
    public int getQueuedTasks() {
        Pools current = pools;
        return current == null ? 0 : current.timers().getQueue().size() + current.saves().getQueue().size();
    }

    @Override
    public long getTaskCount() {
        Pools current = pools;
        return current == null ? 0 : current.timers().getTaskCount() + current.saves().getTaskCount();
    }

    @Override
    public boolean isShutdown() {
        Pools current = pools;
        return current == null || current.timers().isShutdown();
    }

    @Override
    public boolean isTerminated() {
        Pools current = pools;
        return current == null || (current.timers().isTerminated() && current.saves().isTerminated());
    }

    private static Runnable guard(Runnable task) {
        Objects.requireNonNull(task);
        return () -> {
            try {
                task.run();
            } catch (Throwable t) {
                log.error("Error in scheduled task", t);
            }
        };
    }
}
