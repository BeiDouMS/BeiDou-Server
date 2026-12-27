package org.gms.server.hunt;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.constants.id.ItemId;
import org.gms.server.TimerManager;
import org.gms.server.maps.MapleMap;
import org.gms.server.mobvac.MobVacGlobalConfig;
import org.gms.server.mobvac.MobVacManager;
import org.gms.server.mobvac.MobVacMapValidator;
import org.gms.server.mobvac.MobVacPolicyEngine;
import org.gms.server.mobvac.MobVacSession;

import java.awt.Point;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicInteger;

import static org.gms.server.hunt.HuntRules.*;

/**
 * 仅管理在线准入。按真实地图实例串行化磁珠开关和场次变更，不模拟攻击或奖励。
 * 同账号至多一个场次。角色下线后即使没有收到客户端停止请求也会回收。
 */
public final class HuntManager {
    private static final Map<MapleMap, Active> BY_MAP = new ConcurrentHashMap<>();
    private static final Map<Integer, Active> BY_ACCOUNT = new ConcurrentHashMap<>();
    private static final Map<Client, Requests> REQUESTS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final AtomicInteger NEXT = new AtomicInteger();
    private static volatile HuntPolicy policy;
    private static volatile ScheduledFuture<?> task;
    private static HuntPolicy.Source currentSource;

    private HuntManager() {}

    public static synchronized void init() {
        if (task != null && !task.isDone()) return;
        String path = System.getProperty("maple.hunt.policyFile");
        HuntPolicy.Source source = new HuntPolicy.Source(
                Path.of(path == null ? "conf/hunt.properties" : path), path != null);
        currentSource = source;
        task = TimerManager.getInstance().register(() -> sweep(source), 1000, 1000);
        policy = source.read();
    }

    public static void shutdown() {
        synchronized (HuntManager.class) {
            if (task != null) task.cancel(false);
            task = null;
            currentSource = null;
            policy = null;
        }
        REQUESTS.clear();
        inspectAll(true);
    }

    private static long tick() {
        return System.nanoTime() / 1_000_000L;
    }

    private static final class Active {
        final MapleMap map;
        final Character player;
        final Client client;
        final int account;
        final int id = NEXT.updateAndGet(n -> n == Integer.MAX_VALUE ? 1 : n + 1);
        final Request request;
        final Lease lease;
        final int source;
        MobVacSession orb;

        Active(MapleMap map, Character player, Client client, Request request, Lease lease, MobVacSession manual) {
            this.map = map;
            this.player = player;
            this.client = client;
            this.account = client.getAccID();
            this.request = request;
            this.lease = lease;
            this.orb = manual;
            this.source = request.mode() != GATHER ? 0 : manual == null ? CREATED : MANUAL;
        }

        void reply(int op, int reason) {
            if (client.getPlayer() != player || !client.isSessionActive()) return;
            int remaining = reason == OK && op != RELEASE ? seconds(lease.end(), System.currentTimeMillis()) : 0;
            client.sendPacket(HuntPackets.state(request, op, reason, id, player.getId(), remaining, orb, source));
        }
    }

    private static void reject(Client client, Character player, Request request, int reason) {
        client.sendPacket(HuntPackets.state(request, request.op(), reason, request.sessionId(),
                player.getId(), 0, null, 0));
    }

    public static void handle(Client client, Request request) {
        Character player = client.getPlayer();
        if (player == null) return;
        // GM 在同一 JVM 内重启频道会更换 TimerManager 的线程池。
        ScheduledFuture<?> scheduled = task;
        if (scheduled != null && scheduled.isDone()) init();
        MapleMap map = player.getMap();
        if (!request.valid() || map == null || request.mapId() != map.getId()) {
            reject(client, player, request, !request.valid() ? BAD_REQUEST : MAP);
            return;
        }
        synchronized (map) {
            if (client.getPlayer() != player || player.getMap() != map) {
                reject(client, player, request, PLAYER);
                return;
            }
            Requests ids = REQUESTS.computeIfAbsent(client, key -> new Requests());
            Active running = BY_MAP.get(map);
            boolean same = running != null && running.client == client && running.player == player
                    && request.matches(running.request, running.id);
            if (request.op() == RELEASE) {
                if (request.sessionId() == 0) ids.cancel(request.requestId());
                if (same) {
                    if (request.sessionId() == running.id) {
                        ids.rememberReleased(player, map, running.source == MANUAL ? running.orb : null,
                                running.request, running.lease);
                    }
                    finish(running, OK);
                    running.reply(RELEASE, OK);
                } else {
                    // 已释放或原请求尚在途中。不得对当前另一个场次执行任何操作。
                    reject(client, player, request, OK);
                }
                return;
            }
            if (same && (request.op() == PULSE || request.op() == START)) {
                int result = validate(running);
                if (result != OK) {
                    finish(running, result);
                } else {
                    if (request.op() == PULSE) running.lease.pulse(tick());
                    running.reply(request.op(), OK);
                }
                return;
            }
            if (request.op() == PULSE || !ids.accept(request.requestId())) {
                reject(client, player, request, INVALID);
                return;
            }
            if (running != null || BY_ACCOUNT.containsKey(client.getAccID())) {
                reject(client, player, request, running != null && running.player != player ? OCCUPIED : BUSY);
                return;
            }
            begin(client, player, map, request, ids);
        }
    }

    private static void begin(Client client, Character player, MapleMap map, Request request, Requests ids) {
        long now = System.currentTimeMillis();
        Lease lease = new Lease(now, tick(), request.minutes());
        MobVacSession manual = MobVacManager.getSession(map);
        int result = ids.checkResume(request, player, map, manual, lease, now);
        // 必须在激活磁珠前锁定角色原站位。激活后的复核不能把击退位当作新起点。
        if (result == OK) result = inspect(client, player, map, request.mode(), lease, manual, now, false);
        if (result != OK) {
            reject(client, player, request, result);
            return;
        }
        if (request.mode() == GATHER) {
            result = association(manual != null, request.op() == START && request.manual(),
                    ids.confirmed(manual, tick()));
            if (result == CONFIRM) ids.offer(manual, tick());
        }
        if (request.op() == CHECK || result != OK) {
            client.sendPacket(HuntPackets.state(request, request.op(), result, 0, player.getId(),
                    seconds(lease.end(), now), manual, manual == null ? 0 : MANUAL));
            return;
        }

        Active active = new Active(map, player, client, request, lease, manual);
        if (BY_ACCOUNT.putIfAbsent(active.account, active) != null) {
            reject(client, player, request, BUSY);
            return;
        }
        BY_MAP.put(map, active);
        boolean committed = false;
        try {
            if (active.source == CREATED) {
                active.orb = MobVacManager.openForHunt(map, player);
                if (active.orb == null) {
                    reject(client, player, request, BUSY);
                    return;
                }
            }
            // 聚拢后可能立刻被击飞，按已锁定的起点和锚点复核，不能重新取点。
            result = validate(active);
            if (result != OK) {
                reject(client, player, request, result);
                return;
            }
            active.reply(START, OK);
            ids.committed();
            committed = true;
        } finally {
            if (!committed) finish(active, OK);
        }
    }

    private static int validate(Active active) {
        if (BY_MAP.get(active.map) != active) return INVALID;
        if (MobVacManager.getSession(active.map) != active.orb) return ORB_ENDED;
        return inspect(active.client, active.player, active.map, active.request.mode(), active.lease,
                active.orb, System.currentTimeMillis(), true);
    }

    private static int inspect(Client client, Character player, MapleMap map, int mode, Lease lease,
                               MobVacSession orb, long now, boolean running) {
        HuntPolicy current = policy;
        if (current == null) return DISABLED;
        int result = current.authorize(mode, player.getId(), map.getChannel(), map.getId());
        if (result != OK) return result;
        if (!client.isSessionActive() || !client.isLoggedIn() || client.getPlayer() != player
                || player.getClient() != client || !player.isLoggedInWorld() || !player.isAlive()
                || player.isChangingMaps() || player.getMap() != map || map.getCharacterById(player.getId()) != player
                || player.getTrade() != null || player.getPlayerShop() != null || player.getMiniGame() != null
                || client.getCM() != null || client.getQM() != null) return PLAYER;
        if (player.getEventInstance() != null) return MAP;
        result = orbConflict(mode, orb != null, orb != null && orb.getOwnerCharId() == player.getId()
                && orb.getOwnerAccountId() == client.getAccID());
        if (result != OK) return result;
        if (map.getCharacters().size() != 1) return OCCUPIED;

        MobVacGlobalConfig cfg = mode == GATHER ? MobVacManager.getGlobalConfig() : null;
        if (mode == GATHER && cfg == null) return ORB_OFF;
        long orbEnd = 0;
        if (cfg != null) {
            if (!cfg.isGlobalEnabled()) return ORB_OFF;
            MobVacPolicyEngine.Decision decision = MobVacManager.permission(player, cfg);
            if (!decision.allowed()) return ORB_DENIED;
            if (player.getItemQuantity(ItemId.MOB_VAC_ORB, false) <= 0) return NO_ITEM;
            if (orb == null && MobVacManager.coolingDown(player, cfg, now)) return COOLDOWN;
            orbEnd = orb == null ? decision.effectiveExpireAtMs() : earlier(orb.getExpireAtMs(),
                    MobVacPolicyEngine.recomputeExpireAtMs(orb.getStartedAtMs(), decision));
        }
        result = lease.check(now, tick(), current.maxMinutes(), orbEnd);
        if (result != OK) return result;
        if (!MobVacMapValidator.validateMap(map, cfg).allowed()) return MAP;
        if (cfg == null) return OK;
        Point pos = player.getPosition();
        Ground destination;
        if (orb == null) {
            if (running) return ORB_ENDED;
            MobVacMapValidator.SafeAnchor anchor = MobVacMapValidator.computeSafeAnchor(map, player, cfg);
            if (anchor == null) return POSITION;
            destination = new Ground(anchor.x(), anchor.y(), anchor.fhId());
        } else {
            destination = new Ground(orb.getAnchorX(), orb.getAnchorY(), orb.getAnchorFh());
        }
        int safe = cfg.getPortalSafeRadius();
        return HuntFooting.allows(lease, map.getFootholds(), pos, destination, cfg.getAnchorOffsetX(),
                orb == null ? cfg.getGatherRadius() : orb.getGatherRadius(),
                point -> MobVacMapValidator.isTooCloseToPortal(map, point, safe), running, tick()) ? OK : POSITION;
    }

    /** 调用点均持有地图锁。先解绑，再释放本轮新建的磁珠，关闭回调不会二次撤销。 */
    private static void finish(Active active, int reason) {
        if (!BY_MAP.remove(active.map, active)) return;
        BY_ACCOUNT.remove(active.account, active);
        try {
            if (reason != OK) active.reply(REVOKE, reason);
        } finally {
            if (active.source == CREATED && active.orb != null && MobVacManager.getSession(active.map) == active.orb) {
                MobVacManager.releaseForHunt(active.map, active.orb);
            }
        }
    }

    private static void sweep(HuntPolicy.Source source) {
        HuntPolicy next = source.read();
        synchronized (HuntManager.class) {
            if (source != currentSource) return;
            policy = next;
        }
        inspectAll(false);
    }

    /** 丢失一个对象或发送异常时亦回收该场，扫描完其余场次再交由 TimerManager.guard 记录。 */
    private static void inspectAll(boolean shutdown) {
        RuntimeException failure = null;
        for (Active active : BY_MAP.values()) {
            synchronized (active.map) {
                try {
                    int reason = shutdown ? DISABLED : validate(active);
                    if (reason != OK) finish(active, reason);
                } catch (RuntimeException fault) {
                    if (failure == null) failure = fault;
                    try {
                        finish(active, BUSY);
                    } catch (RuntimeException closeFailure) {
                        if (closeFailure != failure) failure.addSuppressed(closeFailure);
                    }
                }
            }
        }
        if (failure != null) throw failure;
    }

    /** 普通挂机期间手动使用磁珠，先停机。需要玩家再次明确操作才开启手动效果。 */
    public static boolean allowManualUse(MapleMap map) {
        synchronized (map) {
            Active active = BY_MAP.get(map);
            if (active == null || active.orb != null) return true;
            finish(active, ORB_ENDED);
            return false;
        }
    }

    public static void onOrbClosed(MapleMap map, MobVacSession orb) {
        synchronized (map) {
            Active active = BY_MAP.get(map);
            if (active != null && active.orb == orb) finish(active, ORB_ENDED);
        }
    }

    public static void onEnter(MapleMap map, Character player) {
        synchronized (map) {
            Active active = BY_MAP.get(map);
            if (active != null && active.player != player) finish(active, OCCUPIED);
        }
    }

    public static void onLeave(MapleMap map, Character player) {
        synchronized (map) {
            Active active = BY_MAP.get(map);
            if (active != null && active.player == player) finish(active, MAP);
        }
    }

    public static void onDeath(MapleMap map, Character player) {
        synchronized (map) {
            Active active = BY_MAP.get(map);
            if (active != null && active.player == player) finish(active, PLAYER);
        }
    }

    public static void onBoss(MapleMap map) {
        synchronized (map) {
            Active active = BY_MAP.get(map);
            if (active != null) finish(active, MAP);
        }
    }
}
