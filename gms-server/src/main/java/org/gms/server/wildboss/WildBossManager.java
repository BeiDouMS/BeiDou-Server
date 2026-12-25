/*
 * BeiDou-Server — 野外 Boss 服务端统一管理与实时状态监控（WildBossManager）
 * Copyright (C) 2026 BeiDou-Server contributors
 * AGPL-3.0
 *
 * 迁移自 21 个 scripts/event/AreaBoss*.js（Door1-6 保留旧机制）。
 * 每 (大区, 频道, Boss定义) 一份独立状态与调度；击杀走 MonsterListener.monsterKilledBy 即时回调。
 * 管理端 1 分钟轮询 getStates() 拉取；倒计时前端按 nextSpawnAt 本地计算。
 */
package org.gms.server.wildboss;

import org.gms.client.Character;
import org.gms.config.GameConfig;
import org.gms.net.server.Server;
import org.gms.net.server.channel.Channel;
import org.gms.net.server.world.Party;
import org.gms.net.server.world.World;
import org.gms.server.TimerManager;
import org.gms.server.life.LifeFactory;
import org.gms.server.life.Monster;
import org.gms.server.maps.MapleMap;
import org.gms.server.wildboss.WildBossDefinitions.Def;
import org.gms.server.wildboss.WildBossStore.KillParticipant;
import org.gms.util.I18nUtil;
import org.gms.util.PacketCreator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.awt.Point;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 野外 Boss 统一调度器（单例，随 ServerManager 启动/关闭）。
 *
 * <p>定义来自 {@link WildBossDefinitions}（Java 常量，重启生效）；运行时状态在内存 Map 中，
 * 每次刷怪/击杀通过 {@link WildBossStore} 落库，管理端从内存 Map 读实时状态。
 */
@Component
public class WildBossManager {

    private static final Logger log = LoggerFactory.getLogger(WildBossManager.class);
    private static final AtomicLong OID_SEQ = new AtomicLong();

    /** 状态枚举。 */
    public enum Status {
        ALIVE, DEAD, DISABLED
    }

    /** 单个 (大区,频道,Boss) 的运行时状态。 */
    public static class BossState {
        private final int worldId;
        private final int channelId;
        private final String defKey;
        private final Def def;
        private volatile Status status = Status.DEAD;
        private boolean removing;
        private long scheduleVersion; // guarded by this state, never shared by different channels
        private volatile Monster monster;
        private volatile ScheduledFuture<?> spawnTask;
        private volatile long nextSpawnAt;
        private volatile long lastKillAt;
        private volatile String lastKillerName;
        private volatile int lastKillerCid;

        BossState(int worldId, int channelId, Def def) {
            this.worldId = worldId;
            this.channelId = channelId;
            this.def = def;
            this.defKey = def.defKey();
        }

        public int getWorldId() { return worldId; }
        public int getChannelId() { return channelId; }
        public String getDefKey() { return defKey; }
        public Def getDef() { return def; }
        public Status getStatus() { return status; }
        public long getNextSpawnAt() { return nextSpawnAt; }
        public long getLastKillAt() { return lastKillAt; }
        public String getLastKillerName() { return lastKillerName; }
        public int getLastKillerCid() { return lastKillerCid; }
        public long getHp() { return monster != null ? monster.getHp() : 0; }
        public long getMaxHp() { return monster != null ? monster.getMaxHp() : 0; }
        public int getMobObjectId() { return monster != null ? monster.getObjectId() : 0; }

        void setStatus(Status s) { this.status = s; }
        void setMonster(Monster m) { this.monster = m; }
        void setSpawnTask(ScheduledFuture<?> t) { this.spawnTask = t; }
        ScheduledFuture<?> getSpawnTask() { return spawnTask; }
        void setNextSpawnAt(long t) { this.nextSpawnAt = t; }
        void setLastKill(long at, int cid, String name) {
            this.lastKillAt = at;
            this.lastKillerCid = cid;
            this.lastKillerName = name;
        }
    }

    /** key = worldId:channelId:defKey。 */
    private final Map<String, BossState> states = new ConcurrentHashMap<>();
    private volatile boolean initialized = false;

    private static String key(int worldId, int channelId, String defKey) {
        return worldId + ":" + channelId + ":" + defKey;
    }

    /** 迁移开关：关闭时不接管刷怪（回退到 AreaBoss*.js）。重启读取，不热更。 */
    public boolean isEnabled() {
        return GameConfig.getServerBoolean("use_wild_boss_manager");
    }

    /** 服务端启动后由 ServerManager 调用：为所有大区/频道/定义建状态并排首刷。 */
    public void init() {
        if (!isEnabled()) {
            log.info("[WildBoss] disabled by game_config.use_wild_boss_manager, skip init");
            return;
        }
        if (initialized) {
            return;
        }
        int count = 0;
        for (World world : Server.getInstance().getWorlds()) {
            for (Channel ch : world.getChannels()) {
                for (Def def : WildBossDefinitions.all()) {
                    BossState st = new BossState(world.getId(), ch.getId(), def);
                    states.put(key(world.getId(), ch.getId(), def.defKey()), st);
                    // 启动即刷（与脚本 em.schedule("start", 0) 一致）；如地图已有则返回不双刷
                    schedule(st, 0);
                    count++;
                }
            }
        }
        initialized = true;
        log.info("[WildBoss] initialized {} states ({} defs)", count, WildBossDefinitions.size());
    }

    /** 关服：取消所有调度。 */
    public void shutdown() {
        for (BossState st : states.values()) {
            ScheduledFuture<?> t = st.getSpawnTask();
            if (t != null) {
                t.cancel(false);
            }
        }
        states.clear();
        initialized = false;
        log.info("[WildBoss] shutdown, all spawn tasks cancelled");
    }

    /** 取状态快照（管理端 1 分钟轮询）。 */
    public List<BossState> getStates() {
        return Collections.unmodifiableList(new ArrayList<>(states.values()));
    }

    /** 可选大区 id 列表（来自实际已初始化的 state）。 */
    public List<Integer> getWorldIds() {
        java.util.Set<Integer> ids = new java.util.LinkedHashSet<>();
        for (BossState st : states.values()) {
            ids.add(st.getWorldId());
        }
        List<Integer> out = new ArrayList<>(ids);
        Collections.sort(out);
        return out;
    }

    /** 指定大区的频道列表（1-based，来自实际 state）。 */
    public List<Integer> getChannelIds(int worldId) {
        java.util.Set<Integer> ids = new java.util.LinkedHashSet<>();
        for (BossState st : states.values()) {
            if (st.getWorldId() == worldId) {
                ids.add(st.getChannelId());
            }
        }
        List<Integer> out = new ArrayList<>(ids);
        Collections.sort(out);
        return out;
    }

    public BossState getState(int worldId, int channelId, String defKey) {
        return states.get(key(worldId, channelId, defKey));
    }

    /** 按 (worldId, 1-based channelId) 找 Channel；不用 List.get 下标，避免 base 混淆。 */
    private Channel findChannel(int worldId, int channelId) {
        World world = Server.getInstance().getWorld(worldId);
        if (world == null) {
            return null;
        }
        for (Channel ch : world.getChannels()) {
            if (ch.getId() == channelId) {
                return ch;
            }
        }
        return null;
    }

    /** 计算实际间隔 = (管理端覆盖值或基准) * 全局倍率（boss_respawn_mob_time_rate，钳制 0~1）。 */
    public long effectiveIntervalSec(Def def) {
        float rate = GameConfig.getServerFloat("boss_respawn_mob_time_rate");
        if (rate <= 0 || rate > 1) {
            rate = 1;
        }
        long base = def.getIntervalOverrideSec() > 0 ? def.getIntervalOverrideSec() : def.baseIntervalSec();
        return Math.max(1, Math.round(base * rate));
    }

    /** 排一次刷怪；delayMs=0 立即。 */
    private void schedule(BossState st, long delayMs) {
        synchronized (st) {
            if (st.getStatus() == Status.DISABLED) return;
            scheduleLocked(st, delayMs);
        }
    }

    private void scheduleLocked(BossState st, long delayMs) {
        ScheduledFuture<?> old = st.getSpawnTask();
        if (old != null) {
            old.cancel(false);
        }
        long intervalMs = effectiveIntervalSec(st.getDef()) * 1000L;
        long at = System.currentTimeMillis() + delayMs;
        st.setNextSpawnAt(at);
        st.setStatus(Status.DEAD);
        long version = ++st.scheduleVersion;
        ScheduledFuture<?> task = TimerManager.getInstance().schedule(() -> {
            synchronized (st) {
                if (version != st.scheduleVersion || st.getStatus() != Status.DEAD) return;
                spawn(st);
            }
        }, Math.max(0, delayMs));
        st.setSpawnTask(task);
        // 落库 DEAD 状态（下次刷新时间）
        persistState(st);
        log.debug("[WildBoss] schedule {} w{}c{} after {}ms (interval {}ms)",
                st.getDefKey(), st.getWorldId(), st.getChannelId(), delayMs, intervalMs);
    }

    /** 真正刷怪：随机坐标或固定点，挂击杀 listener，公告。 */
    private void spawn(BossState st) {
        if (st.getStatus() == Status.DISABLED) {
            return;
        }
        Channel ch = findChannel(st.getWorldId(), st.getChannelId());
        if (ch == null) {
            log.warn("[WildBoss] channel not found w{}c{}", st.getWorldId(), st.getChannelId());
            return;
        }
        MapleMap map = ch.getMapFactory().getMap(st.getDef().mapId());
        if (map == null) {
            log.warn("[WildBoss] map {} not found for {}", st.getDef().mapId(), st.getDefKey());
            return;
        }
        Def def = st.getDef();
        // 防双刷：地图已有同 mobId 则不刷（脚本机制同款检查）
        if (map.getMonsterById(def.mobId()) != null) {
            schedule(st, effectiveIntervalSec(def) * 1000L);
            return;
        }
        Monster mob = LifeFactory.getMonster(def.mobId());
        if (mob == null) {
            log.warn("[WildBoss] mob {} not found for {}", def.mobId(), def.defKey());
            return;
        }
        Point pos;
        if (def.spawnStrategy() == org.gms.server.wildboss.WildBossDefinitions.SpawnStrategy.FIXED) {
            pos = new Point(def.spawnX(), def.spawnY());
        } else if (def.randomPosition() && def.randomXRange() > 0) {
            // 脚本原生坐标：固定 Y + X 随机范围（AreaBoss*.js 的 posY / posX 公式）
            pos = new Point(def.randomXMin() + (int) (Math.random() * def.randomXRange()), def.spawnBaseY());
        } else {
            pos = new Point(def.spawnX(), def.spawnY());
        }
        mob.addListener(new WildBossKillListener(this, st.getWorldId(), st.getChannelId(), st.getDefKey()));
        map.spawnMonsterOnGroundBelow(mob, pos);
        st.setMonster(mob);
        st.setStatus(Status.ALIVE);
        persistState(st);
        if (def.announce()) {
            // i18n key 可能未定义（41 个 def 的 key 尚未逐一录入），缺失时用 boss 名兜底，
            // 避免 NoSuchMessageException 打断刷怪调度（2026-12-07 启动报错根因之一）。
            String announceText;
            try {
                announceText = I18nUtil.getMessage(def.announceI18nKey());
            } catch (Exception e) {
                announceText = mob.getName() + " 出现了。";
            }
            map.broadcastMessage(PacketCreator.serverNotice(6, announceText));
        }
        log.info("[WildBoss] spawned {} mob={} map={} w{}c{}",
                def.defKey(), def.mobId(), def.mapId(), st.getWorldId(), st.getChannelId());
    }

    /** 击杀回调：落库击杀记录（逐队员）+ state 变 DEAD + 重排下次刷新。 */
    public void onKill(int worldId, int channelId, String defKey, Monster mob, Character killer,
                       Map<Integer, Long> takenDamage) {
        BossState st = states.get(key(worldId, channelId, defKey));
        if (st == null) {
            return;
        }
        long now = System.currentTimeMillis();
        long intervalMs = effectiveIntervalSec(st.getDef()) * 1000L;
        long respawnAt = now + intervalMs;

        final long killedVersion;
        synchronized (st) {
            if (st.monster != mob || st.getStatus() == Status.DISABLED || st.removing) return;
            st.setLastKill(now, killer == null ? 0 : killer.getId(), killer == null ? null : killer.getName());
            st.setMonster(null);
            st.setStatus(Status.DEAD);
            killedVersion = st.scheduleVersion;
        }

        // 逐参与者明细：伤害快照 cid→damage，名字从地图玩家取；MVP=伤害最高者
        MapleMap map = mob.getMap();
        List<KillParticipant> participants = new ArrayList<>();
        long mvpDamage = -1;
        int mvpCid = -1;
        for (Map.Entry<Integer, Long> e : takenDamage.entrySet()) {
            if (e.getValue() > mvpDamage) {
                mvpDamage = e.getValue();
                mvpCid = e.getKey();
            }
        }
        Character killerChar = killer;
        for (Map.Entry<Integer, Long> e : takenDamage.entrySet()) {
            Character chr = map == null ? null : map.getCharacterById(e.getKey());
            String name = chr != null ? chr.getName() : (e.getKey() == (killer == null ? -1 : killer.getId())
                    && killerChar != null ? killerChar.getName() : null);
            participants.add(new KillParticipant(e.getKey(),
                    name == null ? "#" + e.getKey() : name, e.getValue(), e.getKey() == mvpCid));
        }
        // 兜底：takenDamage 为空但击杀者存在（如被 GM 秒杀）
        if (participants.isEmpty() && killer != null) {
            participants.add(new KillParticipant(killer.getId(), killer.getName(), 0, true));
        }

        // 2026-12-07 击杀聊天区红色广播（serverNotice type5 → 客户端 MessageType::RED，
        // MessagingHandlers.cpp:511-515）：【击杀通知】：【队员1、队员2】在【频道】频道击杀了【boss名】
        if (map != null) {
            StringBuilder names = new StringBuilder();
            for (KillParticipant p : participants) {
                if (names.length() > 0) {
                    names.append('、');
                }
                names.append(p.name());
            }
            String killerNames = names.length() == 0 ? (killer == null ? "未知" : killer.getName()) : names.toString();
            String notice;
            try {
                notice = I18nUtil.getMessage("WildBoss.kill.notice", killerNames, String.valueOf(channelId), mob.getName());
            } catch (Exception e) {
                notice = "【击杀通知】：【" + killerNames + "】在【" + channelId + "】频道击杀了【" + mob.getName() + "】";
            }
            map.broadcastMessage(PacketCreator.serverNotice(5, notice));
        }

        Long partyId = null;
        if (killer != null) {
            Party party = killer.getParty();
            if (party != null) {
                partyId = (long) party.getId();
            }
        }
        WildBossStore.insertKill(worldId, channelId, defKey, mob.getId(),
                killer == null ? null : killer.getId(), killer == null ? null : killer.getName(),
                partyId, new Timestamp(now), new Timestamp(respawnAt), participants);
        synchronized (st) {
            // A live operation may have changed the state while the kill record was being written.
            if (st.scheduleVersion != killedVersion || st.getStatus() != Status.DEAD || st.removing) return;
            scheduleLocked(st, intervalMs);
        }
        log.info("[WildBoss] killed {} w{}c{} by {} participants={} nextSpawn={}",
                defKey, worldId, channelId, killer == null ? "?" : killer.getName(),
                participants.size(), new Timestamp(respawnAt));
    }

    // ---------- 管理 API ----------

    /** 立即刷：取消当前调度、清旧怪、马上刷。 */
    public boolean spawnNow(int worldId, int channelId, String defKey, String operator) {
        BossState st = states.get(key(worldId, channelId, defKey));
        if (st == null) {
            return false;
        }
        if (!replaceSpawn(st, 0)) return false;
        WildBossStore.insertOp(operator, "SPAWN_NOW", worldId, channelId, defKey, "immediate spawn");
        return true;
    }

    /** Batch requests can only advance a pending spawn. Never remove a live monster. */
    public boolean spawnIfDead(int worldId, int channelId, String defKey, String operator) {
        BossState st = states.get(key(worldId, channelId, defKey));
        if (st == null) return false;
        synchronized (st) {
            if (st.removing || st.getStatus() != Status.DEAD || st.monster != null) return false;
            scheduleLocked(st, 0);
        }
        WildBossStore.insertOp(operator, "SPAWN_NOW", worldId, channelId, defKey, "dead only");
        return true;
    }

    /** 延迟刷新 N 秒。 */
    public boolean delayRespawn(int worldId, int channelId, String defKey, long delaySec, String operator) {
        BossState st = states.get(key(worldId, channelId, defKey));
        if (st == null) {
            return false;
        }
        if (!replaceSpawn(st, Math.max(0, delaySec * 1000L))) return false;
        WildBossStore.insertOp(operator, "DELAY", worldId, channelId, defKey, "delay " + delaySec + "s");
        return true;
    }

    /** 禁用/启用。禁用时取消调度并清怪；启用时按基准间隔重排。 */
    public boolean setEnabled(int worldId, int channelId, String defKey, boolean enabled, String operator) {
        BossState st = states.get(key(worldId, channelId, defKey));
        if (st == null) {
            return false;
        }
        synchronized (st) {
            if (st.removing) return false;
            if (enabled) {
                if (st.getStatus() != Status.DISABLED) return false;
                scheduleLocked(st, 0);
            } else {
                st.removing = true;
                ++st.scheduleVersion;
                ScheduledFuture<?> task = st.getSpawnTask();
                if (task != null) task.cancel(false);
                st.setStatus(Status.DISABLED);
            }
        }
        if (!enabled) {
            try {
                removeExistingMob(st);
                persistState(st);
            } finally {
                synchronized (st) { st.removing = false; }
            }
        }
        WildBossStore.insertOp(operator, enabled ? "ENABLE" : "DISABLE", worldId, channelId, defKey, "");
        return true;
    }

    /** 改间隔（秒）：写内存 def 的覆盖值（重启还原为 Java 常量）。 */
    public boolean setInterval(int worldId, int channelId, String defKey, long intervalSec, String operator) {
        BossState st = states.get(key(worldId, channelId, defKey));
        if (st == null || intervalSec <= 0) {
            return false;
        }
        st.getDef().setIntervalOverrideSec(intervalSec);
        WildBossStore.insertOp(operator, "SET_INTERVAL", worldId, channelId, defKey, "interval=" + intervalSec + "s");
        return true;
    }

    private boolean replaceSpawn(BossState st, long delayMs) {
        synchronized (st) {
            if (st.removing || st.getStatus() == Status.DISABLED) return false;
            st.removing = true;
            ++st.scheduleVersion;
        }
        boolean cleared = false;
        try {
            removeExistingMob(st);
            cleared = true;
        } finally {
            synchronized (st) {
                st.removing = false;
                if (cleared) scheduleLocked(st, delayMs);
            }
        }
        return true;
    }

    private void removeExistingMob(BossState st) {
        Channel ch = findChannel(st.getWorldId(), st.getChannelId());
        if (ch == null) {
            return;
        }
        MapleMap map = ch.getMapFactory().getMap(st.getDef().mapId());
        Monster existing = map == null ? null : map.getMonsterById(st.getDef().mobId());
        if (existing != null) {
            map.killMonster(existing, null, false, 1);
            st.setMonster(null);
        }
    }

    private void persistState(BossState st) {
        try {
            WildBossStore.upsertState(st.getWorldId(), st.getChannelId(), st.getDefKey(),
                    st.getStatus().name(), st.getMobObjectId() == 0 ? null : st.getMobObjectId(),
                    st.getHp(), st.getMaxHp(),
                    st.getNextSpawnAt() == 0 ? null : new Timestamp(st.getNextSpawnAt()),
                    st.getLastKillAt() == 0 ? null : new Timestamp(st.getLastKillAt()),
                    st.getLastKillerCid() == 0 ? null : st.getLastKillerCid(),
                    st.getLastKillerName());
        } catch (Exception e) {
            log.warn("[WildBoss] persistState failed: {}", st.getDefKey(), e);
        }
    }
}
