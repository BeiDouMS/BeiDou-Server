package org.gms.service;

import jakarta.annotation.PreDestroy;
import org.gms.dao.mapper.ManagementAccessMapper;
import org.gms.exception.BizException;
import org.gms.management.AccessService;
import org.gms.management.AdminPermissions;
import org.gms.model.dto.ChannelListRtnDTO;
import org.gms.model.dto.WorldListRtnDTO;
import org.gms.net.netty.GameListenerControl;
import org.gms.net.netty.GameListenerControl.State;
import org.gms.net.netty.GameListenerControl.Status;
import org.gms.net.server.Server;
import org.gms.net.server.channel.Channel;
import org.gms.net.server.world.World;
import org.gms.util.I18nUtil;
import org.gms.util.PacketCreator;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

@Service
public class ServerService {
    public enum Phase { SCHEDULED, CANCELLED, COMPLETED, FAILED }
    public record Countdown(Phase state, long deadline, long remainingSeconds, boolean noticeFailed, boolean auditFailed) {}
    public record ListenerStatus(State state, String revision, int active, int total, Countdown countdown, boolean noticeFailed) {}
    private record Plan(Status expected, int actorId, String actor, long deadline, long auditId, String operation) {}

    private final AccountService accounts;
    private final AccessService access;
    private final ManagementAccessMapper audit;
    private final ScheduledThreadPoolExecutor scheduler = new ScheduledThreadPoolExecutor(1,
            Thread.ofPlatform().daemon().name("game-listener-pause").factory());
    // 仅保留当前进程的一个计划。倒计时、取消、立即操作和到期执行共用监视器。
    private ScheduledFuture<?> future;
    private Plan plan;
    private Countdown last;
    private Status observed;
    private String revision;
    private boolean closed;

    public ServerService(AccountService accounts, AccessService access, ManagementAccessMapper audit) {
        this.accounts = accounts;
        this.access = access;
        this.audit = audit;
        scheduler.setRemoveOnCancelPolicy(true);
    }

    private int expectedChannels() {
        var server = Server.getInstance();
        return server.isOnline() ? server.getAllChannels().size() : 0;
    }

    Status readListeners() {
        return GameListenerControl.live().status(expectedChannels());
    }

    Status switchListeners(boolean start, Status before) {
        try {
            return GameListenerControl.live().change(start, before.revision(), expectedChannels());
        } catch (GameListenerControl.Conflict e) {
            throw conflict();
        } catch (RuntimeException e) {
            throw new BizException(500, I18nUtil.getExceptionMessage("server.listeners.failed"), e);
        }
    }

    private static BizException conflict() {
        return new BizException(409, I18nUtil.getExceptionMessage("server.listeners.changed"));
    }

    private ListenerStatus snapshot(Status current, boolean noticeFailed) {
        if (!current.equals(observed)) {
            revision = UUID.randomUUID().toString();
            observed = current;
        }
        Countdown countdown = last;
        if (plan != null) {
            long remaining = Math.max(0, future.getDelay(TimeUnit.MILLISECONDS));
            countdown = new Countdown(Phase.SCHEDULED, plan.deadline(), (remaining + 999) / 1000, false, false);
        }
        return new ListenerStatus(current.state(), revision, current.active(), current.total(), countdown, noticeFailed);
    }

    public synchronized ListenerStatus listeners() {
        return snapshot(readListeners(), false);
    }

    private Status requireCurrent(String expected, boolean cancelling) {
        if (closed || (plan != null) != cancelling || !listeners().revision().equals(expected)) throw conflict();
        return observed;
    }

    public synchronized ListenerStatus changeListeners(boolean start, String expected) {
        var result = switchListeners(start, requireCurrent(expected, false));
        last = null;
        return snapshot(result, !broadcast(start ? "resumed" : "paused", 0));
    }

    ScheduledFuture<?> enqueue(Runnable task, int minutes) {
        return scheduler.schedule(task, minutes, TimeUnit.MINUTES);
    }

    private boolean authorized(int id, String name) {
        var account = accounts.findById(id);
        return account != null && name.equals(account.getName()) && Integer.valueOf(1).equals(account.getWebadmin())
                && Boolean.FALSE.equals(account.getBanned())
                && (account.getTempban() == null || account.getTempban().getTime() <= System.currentTimeMillis())
                && access.permissions(id).can(AdminPermissions.ROOT);
    }

    public synchronized ListenerStatus schedulePause(String expected, int minutes, UserDetailsImpl actor) {
        if (minutes < 1 || minutes > 60) throw BizException.illegalArgument();
        if (actor == null || actor.getId() == null || actor.getUsername() == null
                || !authorized(actor.getId(), actor.getUsername())) {
            throw new BizException(403, I18nUtil.getExceptionMessage("adminweb.denied"));
        }
        var current = requireCurrent(expected, false);
        if (current.state() != State.RUNNING) throw conflict();
        // HTTP 请求的审计表示已受理。实际执行单独留痕，进程异常退出后保持待核查，不自动重放。
        String operation = "TIMER /server/v1/listeners/stop minutes=" + minutes;
        var row = new ManagementAccessMapper.Attempt(actor.getUsername(), "system:listener:stop", operation);
        if (audit.beginAttempt(row) != 1 || row.getId() <= 0) throw conflict();
        var task = new Plan(current, actor.getId(), actor.getUsername(),
                System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(minutes), row.getId(), operation);
        plan = task;
        revision = UUID.randomUUID().toString();
        try {
            future = enqueue(() -> expire(task), minutes);
            if (!broadcast("scheduled", minutes)) throw new IllegalStateException();
        } catch (RuntimeException failed) {
            finish(task, Phase.FAILED, 500, "failedNotice");
            throw new BizException(500, I18nUtil.getExceptionMessage("server.listeners.failed"));
        }
        return snapshot(current, false);
    }

    public synchronized ListenerStatus cancelPause(String expected) {
        var current = requireCurrent(expected, true);
        finish(plan, Phase.CANCELLED, 20000, "cancelled");
        return snapshot(current, false);
    }

    private synchronized void expire(Plan task) {
        if (closed || plan != task) return;
        int code = 500;
        try {
            if (!authorized(task.actorId(), task.actor())) code = 403;
            else if (!task.expected().equals(readListeners())) code = 409;
            else {
                switchListeners(false, task.expected());
                code = 20000;
            }
        } catch (BizException e) {
            code = e.getErrorCode() == null ? 500 : e.getErrorCode();
        } catch (RuntimeException ignored) {
            code = 500;
        }
        boolean success = code == 20000;
        finish(task, success ? Phase.COMPLETED : Phase.FAILED, code, success ? "paused" : "failedNotice");
    }

    private void finish(Plan task, Phase phase, int code, String message) {
        plan = null;
        if (future != null) future.cancel(false);
        future = null;
        revision = UUID.randomUUID().toString();
        boolean noticeFailed = message != null && !broadcast(message, 0);
        boolean auditFailed;
        try {
            auditFailed = audit.finishAttempt(task.auditId(), task.operation() + " " + phase, code) != 1;
        } catch (RuntimeException ignored) {
            auditFailed = true;
        }
        last = new Countdown(phase, task.deadline(), 0, noticeFailed, auditFailed);
    }

    boolean broadcast(String key, int minutes) {
        try {
            String message = I18nUtil.getMessage("server.listeners." + key, minutes);
            var worlds = Server.getInstance().getWorlds();
            if (worlds.isEmpty()) return false;
            for (var world : worlds) world.broadcastPacket(PacketCreator.serverNotice(6, message));
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    @PreDestroy
    synchronized void closeScheduler() {
        closed = true;
        if (plan != null) finish(plan, Phase.CANCELLED, 20000, null);
        scheduler.shutdownNow();
    }

    public List<WorldListRtnDTO> worldList() {
        List<World> worlds = Server.getInstance().getWorlds();
        return worlds.stream()
                .map(w -> WorldListRtnDTO.builder()
                        .id(w.getId())
                        .expRate(w.getExpRate())
                        .dropRate(w.getDropRate())
                        .mesoRate(w.getMesoRate())
                        .bossDropRate(w.getBossDropRate())
                        .questRate(w.getQuestRate())
                        .travelRate(w.getTravelRate())
                        .fishingRate(w.getFishingRate())
                        .build())
                .toList();
    }

    public List<ChannelListRtnDTO> channelList(int worldId) {
        List<Channel> channels = Server.getInstance().getWorld(worldId).getChannels();
        return channels.stream()
                .map(c -> ChannelListRtnDTO.builder().id(c.getId()).worldId(c.getWorld()).build())
                .toList();
    }
}
