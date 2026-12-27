package org.gms.server.mobvac;

import com.alibaba.fastjson2.JSONObject;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.constants.id.ItemId;
import org.gms.net.server.Server;
import org.gms.net.server.channel.Channel;
import org.gms.net.server.world.World;
import org.gms.server.TimerManager;
import org.gms.server.hunt.HuntManager;
import org.gms.server.hunt.HuntRules;
import org.gms.server.life.Monster;
import org.gms.server.maps.MapleMap;
import org.gms.util.I18nUtil;
import org.gms.util.PacketCreator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Point;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 聚灵磁珠（地图吸怪道具）全生命周期运行时调度器。
 *
 * <p>职责：
 * <ul>
 *   <li>缓存并热重载全局配置与个人规则；</li>
 *   <li>处理道具 {@link ItemId#MOB_VAC_ORB} 使用（不消耗、防抖、四层策略裁决、地图准入、同图互斥、聚怪与刷新重定向）；</li>
 *   <li>全路径自动解除（离图/换线/掉线/死亡/单次到期/授权截止/挂机超时/刷出精英或Boss/后台强关）；</li>
 *   <li>全链路审计日志落库与后台一体化管控接口支撑。</li>
 * </ul>
 */
public final class MobVacManager {
    private static final Logger log = LoggerFactory.getLogger(MobVacManager.class);

    /** 合法吸怪重锚后给予怪物的反外挂位移宽限期（ms）。 */
    private static final long VAC_GATHER_GRACE_MS = 2_500L;

    private static volatile MobVacGlobalConfig globalConfig = MobVacGlobalConfig.defaults();
    /** key = "CHARACTER:<id>" 或 "ACCOUNT:<id>" */
    private static final Map<String, MobVacUserRule> userRules = new ConcurrentHashMap<>();
    /** key = "world:channel:mapId" */
    private static final Map<String, MobVacSession> activeSessions = new ConcurrentHashMap<>();
    /** 同角色开关防抖记录：charId -> lastToggleMs */
    private static final Map<Integer, Long> lastToggleMs = new ConcurrentHashMap<>();

    private static volatile ScheduledFuture<?> sweepTask;

    private MobVacManager() {
    }

    // ==================== 启动初始化与热重载 ====================

    public static void init() {
        reload();
        HuntManager.init();
        if (sweepTask == null) {
            sweepTask = TimerManager.getInstance().register(MobVacManager::sweepActiveSessions, 30_000L, 30_000L);
        }
        log.info(I18nUtil.getLogMessage("MobVac.init.done"),
                globalConfig.isGlobalEnabled(), globalConfig.getAccessMode(), userRules.size());
    }

    public static void shutdown() {
        try {
            HuntManager.shutdown();
        } finally {
            clearSessions();
        }
    }

    private static void clearSessions() {
        ScheduledFuture<?> task = sweepTask;
        if (task != null) {
            task.cancel(false);
            sweepTask = null;
        }
        for (MobVacSession s : new ArrayList<>(activeSessions.values())) {
            s.cancelExpireTask();
        }
        activeSessions.clear();
    }

    public static void reload() {
        globalConfig = MobVacStore.loadGlobalConfig();
        userRules.clear();
        for (MobVacUserRule r : MobVacStore.loadAllUserRules()) {
            userRules.put(ruleKey(r.getTargetType(), r.getTargetId()), r);
        }
    }

    public static MobVacGlobalConfig getGlobalConfig() {
        return globalConfig;
    }

    public static List<MobVacUserRule> getAllUserRules() {
        List<MobVacUserRule> list = new ArrayList<>(userRules.values());
        list.sort(Comparator.comparing(
                MobVacUserRule::getUpdatedAt,
                Comparator.nullsLast(Comparator.reverseOrder())));
        return list;
    }

    public static List<MobVacSession> listActiveSessions() {
        List<MobVacSession> list = new ArrayList<>(activeSessions.values());
        list.sort(Comparator.comparingLong(MobVacSession::getStartedAtMs).reversed());
        return list;
    }

    public static boolean isMapVacActive(MapleMap map) {
        return getSession(map) != null;
    }

    public static MobVacSession getSession(MapleMap map) {
        if (map == null) {
            return null;
        }
        MobVacSession session = activeSessions.get(sessionKey(map.getWorld(), map.getChannel(), map.getId()));
        return session != null && session.inMap(map) ? session : null;
    }

    // ==================== 玩家使用道具入口（不消耗） ====================

    public static void handleUseItem(Client c, Character chr, short slot) {
        if (c == null || chr == null) {
            return;
        }
        MapleMap map = chr.getMap();
        if (map == null || !chr.isAlive()) {
            c.sendPacket(PacketCreator.enableActions());
            return;
        }
        synchronized (map) {
            if (!currentVisit(map, chr, c) || !chr.isAlive() || chr.isChangingMaps()
                    || chr.getEventInstance() != null) {
                c.sendPacket(PacketCreator.enableActions());
                return;
            }
            useOrb(c, chr, map);
        }
    }

    /** 单独的停止入口。仅本次在场的持有人可停，丢失道具、冷却中仍可主动结束。 */
    public static void handleManualClose(Client c, Character chr, MapleMap map, MobVacSession expected) {
        if (c == null || chr == null) return;
        try {
            if (map == null || expected == null) return;
            synchronized (map) {
                if (!currentVisit(map, chr, c)) return;
                MobVacSession session = getSession(map);
                if (session != expected || !session.heldBy(chr) || c.getAccID() != session.getOwnerAccountId()) return;
                lastToggleMs.put(chr.getId(), System.currentTimeMillis());
                closeVac(map, session, "MANUAL_CLOSE", "PLAYER", chr.getName(),
                        I18nUtil.getMessage("MobVac.close.manual", chr.getName()));
            }
        } finally {
            c.sendPacket(PacketCreator.enableActions());
        }
    }

    private static boolean currentVisit(MapleMap map, Character chr, Client c) {
        return c != null && chr.getMap() == map && map.getCharacterById(chr.getId()) == chr
                && chr.getClient() == c && c.getPlayer() == chr;
    }

    private static void useOrb(Client c, Character chr, MapleMap map) {
        if (chr.getItemQuantity(ItemId.MOB_VAC_ORB, false) <= 0) {
            chr.dropMessage(5, I18nUtil.getMessage("MobVac.deny.missingItem"));
            c.sendPacket(PacketCreator.enableActions());
            return;
        }

        MobVacGlobalConfig cfg = globalConfig;
        long nowMs = System.currentTimeMillis();

        // 防抖冷却
        int cdSec = cfg.getToggleCooldownSec();
        if (cdSec > 0) {
            Long prev = lastToggleMs.get(chr.getId());
            if (prev != null && nowMs - prev < cdSec * 1000L) {
                long remain = (cdSec * 1000L - (nowMs - prev) + 999L) / 1000L;
                chr.dropMessage(5, I18nUtil.getMessage("MobVac.deny.cooldown", remain));
                c.sendPacket(PacketCreator.enableActions());
                return;
            }
        }

        // 只允许同次进图的本人换点，禁止同号重登或同图其他角色抢占。
        MobVacSession existing = getSession(map);
        if (existing != null && (!existing.heldBy(chr) || existing.getOwnerAccountId() != c.getAccID())) {
            String msg = I18nUtil.getMessage("MobVac.deny.occupied", existing.getOwnerName());
            chr.dropMessage(5, msg);
            recordPlayerAudit("DENY_OCCUPIED", chr, map, 0, 0, "", 0, "DENY", msg);
            c.sendPacket(PacketCreator.enableActions());
            return;
        }

        // 四层策略裁决（总开关 > 个人黑名单 > 个人白名单 > 全局策略）
        MobVacPolicyEngine.Decision decision = permission(chr, cfg);

        if (!decision.allowed()) {
            if (existing != null) {
                closeVac(map, existing, "ADMIN_POLICY_REVOKE", "SYSTEM", chr.getName(),
                        I18nUtil.getMessage("MobVac.close.policyRevoked"));
            }
            String msg = formatPolicyDenyMessage(decision);
            chr.dropMessage(5, msg);
            recordPlayerAudit(decision.code().name(), chr, map, 0, 0,
                    decision.policySource(), 0, "DENY", msg);
            MobVacAntiCheatEngine.recordUnauthorizedAttempt(chr, map, decision.code().name());
            c.sendPacket(PacketCreator.enableActions());
            return;
        }

        // 地图准入与三层 Boss/精英校验
        MobVacMapValidator.MapCheckResult mapCheck = MobVacMapValidator.validateMap(map, cfg);
        if (!mapCheck.allowed()) {
            String msg = I18nUtil.getMessage(mapCheck.i18nKey());
            chr.dropMessage(5, msg);
            recordPlayerAudit("DENY_" + mapCheck.code().name(), chr, map, 0, 0,
                    decision.policySource(), 0, "DENY", mapCheck.detail());
            c.sendPacket(PacketCreator.enableActions());
            return;
        }

        // 角色站位与安全锚点计算
        MobVacMapValidator.SafeAnchor anchor = MobVacMapValidator.computeSafeAnchor(map, chr, cfg);
        if (anchor == null) {
            String msg = I18nUtil.getMessage("MobVac.deny.invalidPos");
            chr.dropMessage(5, msg);
            recordPlayerAudit("DENY_INVALID_POSITION", chr, map, 0, 0,
                    decision.policySource(), 0, "DENY", msg);
            c.sendPacket(PacketCreator.enableActions());
            return;
        }

        // 传送门安全禁区检查（校验玩家位置与锚点）
        if (MobVacMapValidator.isTooCloseToPortal(map, chr.getPosition(), cfg.getPortalSafeRadius())
                || MobVacMapValidator.isTooCloseToPortal(map, new Point(anchor.x(), anchor.y()), cfg.getPortalSafeRadius())) {
            String msg = I18nUtil.getMessage("MobVac.deny.portalZone", cfg.getPortalSafeRadius());
            chr.dropMessage(5, msg);
            recordPlayerAudit("DENY_PORTAL_ZONE", chr, map, anchor.x(), anchor.y(),
                    decision.policySource(), 0, "DENY", msg);
            c.sendPacket(PacketCreator.enableActions());
            return;
        }

        if (!HuntManager.allowManualUse(map)) {
            chr.dropMessage(5, I18nUtil.getMessage("MobVac.deny.huntActive"));
        } else if (existing == null) {
            activate(chr, map, cfg, decision, anchor, nowMs);
        } else {
            relocate(chr, map, existing, cfg, decision, anchor);
        }
        c.sendPacket(PacketCreator.enableActions());
    }

    public static MobVacPolicyEngine.Decision permission(Character chr, MobVacGlobalConfig cfg) {
        MobVacUserRule charRule = userRules.get(ruleKey(MobVacUserRule.TARGET_CHARACTER, chr.getId()));
        MobVacUserRule acctRule = userRules.get(ruleKey(MobVacUserRule.TARGET_ACCOUNT, chr.getClient().getAccID()));
        return MobVacPolicyEngine.evaluate(cfg, charRule, acctRule, LocalDateTime.now(MobVacPolicyEngine.SERVER_ZONE));
    }

    public static boolean coolingDown(Character chr, MobVacGlobalConfig cfg, long nowMs) {
        Long prev = lastToggleMs.get(chr.getId());
        return prev != null && nowMs - prev < cfg.getToggleCooldownSec() * 1000L;
    }

    /** 只允许在原地图临界区内调用。不会把已有手动磁珠反向切换为关闭。 */
    public static MobVacSession openForHunt(MapleMap map, Character chr) {
        synchronized (map) {
            long now = System.currentTimeMillis();
            MobVacGlobalConfig cfg = globalConfig;
            if (getSession(map) != null || !currentVisit(map, chr, chr.getClient()) || !chr.isAlive()
                    || chr.getItemQuantity(ItemId.MOB_VAC_ORB, false) <= 0 || coolingDown(chr, cfg, now)) return null;
            MobVacPolicyEngine.Decision decision = permission(chr, cfg);
            if (!decision.allowed() || !MobVacMapValidator.validateMap(map, cfg).allowed()) return null;
            MobVacMapValidator.SafeAnchor anchor = MobVacMapValidator.computeSafeAnchor(map, chr, cfg);
            if (anchor == null || map.getCharacters().size() != 1 || map.getCharacterById(chr.getId()) != chr
                    || MobVacMapValidator.isTooCloseToPortal(map, chr.getPosition(), cfg.getPortalSafeRadius())
                    || MobVacMapValidator.isTooCloseToPortal(map, new Point(anchor.x(), anchor.y()), cfg.getPortalSafeRadius())) {
                return null;
            }
            return activate(chr, map, cfg, decision, anchor, now);
        }
    }

    public static void releaseForHunt(MapleMap map, MobVacSession created) {
        closeVac(map, created, "HUNT_RELEASE", "SYSTEM", created.getOwnerName(), null);
    }

    private static MobVacSession activate(Character chr, MapleMap map, MobVacGlobalConfig cfg,
                                          MobVacPolicyEngine.Decision decision,
                                          MobVacMapValidator.SafeAnchor anchor, long nowMs) {
        int accId = chr.getClient().getAccID();
        // 原子抢占地图锁（彻底杜绝两人同帧双击导致双开）
        String key = sessionKey(map.getWorld(), map.getChannel(), map.getId());
        MobVacSession newSession = MobVacSession.builder()
                .worldId(map.getWorld())
                .channelId(map.getChannel())
                .mapId(map.getId())
                .mapName(map.getMapName() == null ? String.valueOf(map.getId()) : map.getMapName())
                .ownerAccountId(accId)
                .ownerCharId(chr.getId())
                .ownerName(chr.getName())
                .anchorX(anchor.x())
                .anchorY(anchor.y())
                .anchorFh(anchor.fhId())
                .anchorFhMinX(anchor.fhMinX())
                .anchorFhMaxX(anchor.fhMaxX())
                .anchorFhY1(anchor.fhY1())
                .anchorFhY2(anchor.fhY2())
                .gatherRadius(cfg.getGatherRadius())
                .policySource(decision.policySource())
                .durationMinutes(decision.durationMinutes())
                .startedAtMs(nowMs)
                .expireAtMs(decision.effectiveExpireAtMs())
                .lastActivityAtMs(nowMs)
                .build();
        newSession.bind(map, chr);

        MobVacSession raced = activeSessions.putIfAbsent(key, newSession);
        if (raced != null) {
            String msg = I18nUtil.getMessage("MobVac.deny.occupied", raced.getOwnerName());
            chr.dropMessage(5, msg);
            recordPlayerAudit("DENY_OCCUPIED", chr, map, anchor.x(), anchor.y(),
                    decision.policySource(), 0, "DENY", msg);
            return null;
        }

        try {
            publish(chr, map, newSession, anchor, decision, nowMs, false);
            return newSession;
        } catch (RuntimeException ex) {
            closeVac(map, newSession, "OPEN_FAILED", "SYSTEM", chr.getName(), null);
            throw ex;
        }
    }

    /** 地图锁内换成新对象。旧定时器、关联确认及恢复凭据均按对象身份失效。 */
    private static void relocate(Character chr, MapleMap map, MobVacSession old, MobVacGlobalConfig cfg,
                                 MobVacPolicyEngine.Decision decision, MobVacMapValidator.SafeAnchor anchor) {
        long now = System.currentTimeMillis();
        MobVacSession next = old.relocated(anchor, decision, cfg.getGatherRadius(), now);
        if (next == null) {
            closeVac(map, old, "AUTO_CLOSE_EXPIRED", "SYSTEM", chr.getName(), I18nUtil.getMessage("MobVac.close.expired"));
            return;
        }
        String key = sessionKey(map.getWorld(), map.getChannel(), map.getId());
        if (activeSessions.computeIfPresent(key, (k, current) -> current == old ? next : current) != next) return;
        old.cancelExpireTask();
        try {
            // 先替换再撤原挂机。旧场的 finish 只能释放自己创建的原对象，不会关闭新手动磁珠。
            HuntManager.onOrbClosed(map, old);
            publish(chr, map, next, anchor, decision, now, true);
        } catch (RuntimeException ex) {
            closeVac(map, next, "MOVE_FAILED", "SYSTEM", chr.getName(), null);
            throw ex;
        }
    }

    private static void publish(Character chr, MapleMap map, MobVacSession newSession,
                                MobVacMapValidator.SafeAnchor anchor, MobVacPolicyEngine.Decision decision,
                                long nowMs, boolean relocated) {
        lastToggleMs.put(chr.getId(), nowMs);
        scheduleExpiration(map, newSession, nowMs);

        // 聚拢本图已有普通怪物到锚点并同步给全图客户端
        int gatheredCount = gatherExistingMobs(map, newSession, nowMs);
        map.broadcastMessage(MobVacPackets.activeState(newSession, nowMs, eligibleOids(map, newSession)));

        String durationText = newSession.getExpireAtMs() <= 0L
                ? I18nUtil.getMessage("MobVac.duration.unlimited")
                : I18nUtil.getMessage("MobVac.duration.minutes", Math.max(1, (newSession.remainingSeconds(nowMs) + 59) / 60));
        map.broadcastMessage(PacketCreator.serverNotice(6, relocated
                ? I18nUtil.getMessage("MobVac.move.broadcast", chr.getName(), anchor.x(), anchor.y(), durationText)
                : I18nUtil.getMessage("MobVac.open.broadcast", chr.getName(), durationText)));

        recordPlayerAudit(relocated ? "MOVE_OK" : "OPEN_OK", chr, map, anchor.x(), anchor.y(),
                decision.policySource(), decision.durationMinutes(), "OK",
                "gathered=" + gatheredCount + ", expireAt=" + newSession.getExpireAtMs());
        log.info(I18nUtil.getLogMessage("MobVac.open.log"),
                chr.getName(), chr.getId(), map.getChannel(), map.getId(),
                anchor.x(), anchor.y(), gatheredCount, decision.policySource(), decision.durationMinutes());
    }

    // ==================== 刷新点重定向与生命周期钩子 ====================

    /** 统一用于新刷、复活和移动回包。保留原生出生点，不改刷新数量、频率和资格。 */
    public static void redirectSpawnedMonster(MapleMap map, Monster mob) {
        if (map == null || mob == null) return;
        synchronized (map) {
            MobVacSession session = anchorFor(map, mob);
            if (session != null) place(mob, session, System.currentTimeMillis());
        }
    }

    /** 仅已授权地图中的合格存活普通怪受控，同号副本不继承。 */
    public static MobVacSession anchorFor(MapleMap map, Monster mob) {
        MobVacSession session = getSession(map);
        if (session == null || !globalConfig.isGlobalEnabled() || !MobVacMapValidator.isEligibleMob(mob)
                || session.remainingSeconds(System.currentTimeMillis()) == 0) return null;
        return session;
    }

    /** 正常移动审查完成后才恢复服务端站点，不重复延长合法重定位的位移宽限。 */
    public static boolean pinMovement(MapleMap map, Monster monster) {
        if (map == null || monster == null || getSession(map) == null) return false;
        synchronized (map) {
            MobVacSession session = anchorFor(map, monster);
            if (session == null || map.getMonsterByOid(monster.getObjectId()) != monster) return false;
            monster.setPosition(session.anchorPoint());
            monster.setFh(session.getAnchorFh());
            return true;
        }
    }

    public static int[] eligibleOids(MapleMap map, MobVacSession session) {
        if (session == null || getSession(map) != session) return new int[0];
        return map.getAllMonsters().stream().filter(MobVacMapValidator::isEligibleMob)
                .mapToInt(Monster::getObjectId).toArray();
    }

    private static void place(Monster mob, MobVacSession session, long nowMs) {
        mob.setPosition(session.anchorPoint());
        mob.setFh(session.getAnchorFh());
        mob.setVacGraceUntilMs(nowMs + VAC_GATHER_GRACE_MS);
    }

    /** 进图时向新进入玩家下发本图吸怪状态。 */
    public static void onEnterMap(MapleMap map, Character chr) {
        if (map == null || chr == null) {
            return;
        }
        Client c = chr.getClient();
        synchronized (map) {
            if (!currentVisit(map, chr, c)) return;
            HuntManager.onEnter(map, chr);
            MobVacSession session = getSession(map);
            if (session != null) {
                c.sendPacket(MobVacPackets.activeState(session, System.currentTimeMillis(), eligibleOids(map, session)));
            } else {
                c.sendPacket(MobVacPackets.inactiveState(map.getId()));
            }
        }
    }

    /** 离开地图/换线/进商城/掉线自动解除。 */
    public static void onLeaveMap(MapleMap map, Character chr) {
        if (map == null || chr == null) {
            return;
        }
        synchronized (map) {
            MobVacSession expected = ownedByVisit(map, chr);
            HuntManager.onLeave(map, chr);
            if (expected != null) {
                closeVac(map, expected, "AUTO_CLOSE_LEAVE", "SYSTEM", chr.getName(),
                        I18nUtil.getMessage("MobVac.close.leave", chr.getName()));
            }
        }
    }

    /** 开启者死亡自动解除（防止原地复活被怪堆反复秒杀）。 */
    public static void onPlayerDeath(Character chr) {
        MapleMap map = chr == null ? null : chr.getMap();
        if (map == null) return;
        synchronized (map) {
            MobVacSession expected = ownedByVisit(map, chr);
            HuntManager.onDeath(map, chr);
            if (expected != null) {
                closeVac(map, expected, "AUTO_CLOSE_DEATH", "SYSTEM", chr.getName(),
                        I18nUtil.getMessage("MobVac.close.death", chr.getName()));
            }
        }
    }

    /** 离图回调发生在移出成员表之后，重登则可能已有相同 ID 的新角色对象。 */
    private static MobVacSession ownedByVisit(MapleMap map, Character chr) {
        MobVacSession expected = getSession(map);
        if (expected == null || !expected.heldBy(chr)) return null;
        Character current = map.getCharacterById(chr.getId());
        return HuntRules.ownsVisit(expected.getOwnerCharId(), chr.getId(), chr, current) ? expected : null;
    }

    /** 刷新开启者活跃时间（攻击/击杀时调用，避免正常刷怪被误判挂机）。 */
    public static void touchActivity(Character chr) {
        if (chr == null || chr.getMap() == null) {
            return;
        }
        MobVacSession session = getSession(chr.getMap());
        if (session != null && session.heldBy(chr)) {
            session.setLastActivityAtMs(System.currentTimeMillis());
        }
    }

    /** 地图刷出 Boss 或精英怪时的联动保护。 */
    public static void onBossOrEliteSpawned(MapleMap map, Monster mob) {
        if (map == null || mob == null) {
            return;
        }
        if (!mob.isBoss() && !mob.isElite()) {
            return;
        }
        HuntManager.onBoss(map);
        if (!globalConfig.isAbortOnEliteOrBoss()) return;
        MobVacSession session = getSession(map);
        if (session != null) {
            closeVac(map, session, "AUTO_CLOSE_BOSS_OR_ELITE", "SYSTEM", "system",
                    I18nUtil.getMessage("MobVac.close.bossOrElite"));
        }
    }

    // ==================== 后台热更新与强关操作 ====================

    public static MobVacGlobalConfig updateGlobalConfig(MobVacGlobalConfig input, String operator) {
        input.setUpdatedBy(operator);
        MobVacGlobalConfig saved = MobVacStore.saveGlobalConfig(input);
        globalConfig = saved;

        JSONObject detail = new JSONObject();
        detail.put("globalEnabled", saved.isGlobalEnabled());
        detail.put("accessMode", saved.getAccessMode());
        detail.put("globalStartTime", MobVacPolicyEngine.formatTime(saved.getGlobalStartTime()));
        detail.put("globalEndTime", MobVacPolicyEngine.formatTime(saved.getGlobalEndTime()));
        detail.put("globalDurationMinutes", saved.getGlobalDurationMinutes());
        detail.put("anticheatEnabled", saved.isAnticheatEnabled());
        detail.put("anticheatAction", saved.getAnticheatAction());
        MobVacStore.insertAuditLog(MobVacStore.AuditLogRow.builder()
                .eventType("ADMIN_UPDATE_GLOBAL")
                .actorType("ADMIN")
                .characterName(operator)
                .policySource("ADMIN")
                .result("OK")
                .reason("更新全局与反外挂配置")
                .detailJson(detail.toJSONString())
                .build());

        reconcileActiveSessions(operator);
        return saved;
    }

    public static MobVacUserRule saveUserRule(MobVacUserRule input, String operator) {
        if (input.getId() == null) {
            input.setCreatedBy(operator);
        }
        input.setUpdatedBy(operator);
        MobVacUserRule saved = MobVacStore.saveUserRule(input);
        userRules.put(ruleKey(saved.getTargetType(), saved.getTargetId()), saved);

        JSONObject detail = new JSONObject();
        detail.put("ruleId", saved.getId());
        detail.put("targetType", saved.getTargetType());
        detail.put("targetId", saved.getTargetId());
        detail.put("targetName", saved.getTargetName());
        detail.put("ruleMode", saved.getRuleMode());
        detail.put("enabled", saved.isEnabled());
        detail.put("windowMode", saved.getWindowMode());
        detail.put("durationMode", saved.getDurationMode());
        detail.put("durationMinutes", saved.getDurationMinutes());
        MobVacStore.insertAuditLog(MobVacStore.AuditLogRow.builder()
                .eventType("ADMIN_SAVE_USER_RULE")
                .actorType("ADMIN")
                .accountId(MobVacUserRule.TARGET_ACCOUNT.equals(saved.getTargetType()) ? saved.getTargetId() : 0)
                .characterId(MobVacUserRule.TARGET_CHARACTER.equals(saved.getTargetType()) ? saved.getTargetId() : 0)
                .characterName(operator)
                .policySource("ADMIN")
                .result("OK")
                .reason(saved.getTargetType() + ":" + saved.getTargetId() + " (" + saved.getRuleMode() + ")")
                .detailJson(detail.toJSONString())
                .build());

        reconcileActiveSessions(operator);
        return saved;
    }

    public static boolean deleteUserRule(long id, String operator) {
        MobVacUserRule target = null;
        for (MobVacUserRule r : userRules.values()) {
            if (r.getId() != null && r.getId() == id) {
                target = r;
                break;
            }
        }
        boolean deleted = MobVacStore.deleteUserRule(id);
        if (target != null) {
            userRules.remove(ruleKey(target.getTargetType(), target.getTargetId()));
        } else {
            reload();
        }
        if (deleted) {
            MobVacStore.insertAuditLog(MobVacStore.AuditLogRow.builder()
                    .eventType("ADMIN_DELETE_USER_RULE")
                    .actorType("ADMIN")
                    .characterName(operator)
                    .policySource("ADMIN")
                    .result("OK")
                    .reason("删除个人规则 ID=" + id + (target != null ? " (" + target.getTargetName() + ")" : ""))
                    .build());
            reconcileActiveSessions(operator);
        }
        return deleted;
    }

    /** 管理员单图强关。 */
    public static boolean forceCloseMap(int worldId, int channelId, int mapId, String operator) {
        String key = sessionKey(worldId, channelId, mapId);
        MobVacSession session = activeSessions.get(key);
        if (session == null) {
            return false;
        }
        return forceClose(session, operator);
    }

    private static boolean forceClose(MobVacSession session, String operator) {
        int channelId = session.getChannelId();
        int mapId = session.getMapId();
        MapleMap map = resolveMap(session.getWorldId(), channelId, mapId);
        if (session.inMap(map)) {
            return closeVac(map, session, "ADMIN_FORCE_CLOSE", "ADMIN", operator,
                    I18nUtil.getMessage("MobVac.close.adminForce"));
        } else {
            if (!detach(session)) return false;
            MobVacStore.insertAuditLog(MobVacStore.AuditLogRow.builder()
                    .eventType("ADMIN_FORCE_CLOSE")
                    .actorType("ADMIN")
                    .accountId(session.getOwnerAccountId())
                    .characterId(session.getOwnerCharId())
                    .characterName(operator)
                    .channelId(channelId)
                    .mapId(mapId)
                    .policySource("ADMIN")
                    .result("OK")
                    .reason("管理员强制关闭")
                    .build());
        }
        return true;
    }

    /** 管理员一键全服熔断关闭所有正在运行的吸怪地图。 */
    public static int forceCloseAll(String operator) {
        List<MobVacSession> snapshot = new ArrayList<>(activeSessions.values());
        int closed = 0;
        for (MobVacSession s : snapshot) {
            if (forceClose(s, operator)) {
                closed++;
            }
        }
        MobVacStore.insertAuditLog(MobVacStore.AuditLogRow.builder()
                .eventType("ADMIN_FORCE_CLOSE_ALL")
                .actorType("ADMIN")
                .characterName(operator)
                .policySource("ADMIN")
                .result("OK")
                .reason("全服一键熔断关闭数量=" + closed)
                .build());
        return closed;
    }

    /** 配置/个人规则热修改后，即时重算所有在线吸怪会话：失权即关、时长变更即重排。 */
    public static void reconcileActiveSessions(String operator) {
        long nowMs = System.currentTimeMillis();
        LocalDateTime nowLdt = LocalDateTime.now(MobVacPolicyEngine.SERVER_ZONE);
        MobVacGlobalConfig cfg = globalConfig;

        for (MobVacSession session : new ArrayList<>(activeSessions.values())) {
            MobVacUserRule charRule = userRules.get(ruleKey(MobVacUserRule.TARGET_CHARACTER, session.getOwnerCharId()));
            MobVacUserRule acctRule = userRules.get(ruleKey(MobVacUserRule.TARGET_ACCOUNT, session.getOwnerAccountId()));
            MobVacPolicyEngine.Decision decision = MobVacPolicyEngine.evaluate(cfg, charRule, acctRule, nowLdt);
            MapleMap map = resolveMap(session.getWorldId(), session.getChannelId(), session.getMapId());

            if (!session.inMap(map)) {
                detach(session);
                continue;
            }
            boolean extraForbidden = cfg.parseForbiddenMapIds().contains(session.getMapId());
            if (!decision.allowed() || extraForbidden) {
                String msg = I18nUtil.getMessage("MobVac.close.policyRevoked");
                if (map != null) {
                    closeVac(map, session, "ADMIN_POLICY_REVOKE", "ADMIN", operator, msg);
                } else {
                    detach(session);
                }
                continue;
            }

            long newExpireMs = MobVacPolicyEngine.recomputeExpireAtMs(session.getStartedAtMs(), decision);
            if (newExpireMs > 0L && newExpireMs <= nowMs) {
                if (map != null) {
                    closeVac(map, session, "AUTO_CLOSE_EXPIRED", "SYSTEM", operator,
                            I18nUtil.getMessage("MobVac.close.expired"));
                }
                continue;
            }
            synchronized (map) {
                if (getSession(map) != session) continue;
                if (newExpireMs != session.getExpireAtMs() || session.getGatherRadius() != cfg.getGatherRadius()) {
                    session.setExpireAtMs(newExpireMs);
                    session.setDurationMinutes(decision.durationMinutes());
                    session.setPolicySource(decision.policySource());
                    session.setGatherRadius(cfg.getGatherRadius());
                    scheduleExpiration(map, session, nowMs);
                    map.broadcastMessage(MobVacPackets.activeState(session, nowMs, eligibleOids(map, session)));
                }
            }
        }
    }

    // ==================== 内部实现 ====================

    private static int gatherExistingMobs(MapleMap map, MobVacSession session, long nowMs) {
        int count = 0;
        for (Monster mob : map.getAllMonsters()) {
            if (!MobVacMapValidator.isEligibleMob(mob)) {
                continue;
            }
            if (map.getMonsterByOid(mob.getObjectId()) != mob) continue;
            place(mob, session, nowMs);
            // 只对刚进入视野的怪物发首次出生，已见怪保留攻击、受击及在途伤害。
            map.moveMonster(mob, session.anchorPoint());
            count++;
        }
        return count;
    }

    private static void scheduleExpiration(MapleMap map, MobVacSession session, long nowMs) {
        session.cancelExpireTask();
        long exp = session.getExpireAtMs();
        if (exp <= 0L) {
            return;
        }
        long delayMs = Math.max(1_000L, exp - nowMs);
        ScheduledFuture<?> task = TimerManager.getInstance().schedule(() -> {
            synchronized (map) {
                if (getSession(map) != session || session.getExpireAtMs() != exp) return;
                String eventType = session.getDurationMinutes() > 0 ? "AUTO_CLOSE_DURATION" : "AUTO_CLOSE_EXPIRED";
                closeVac(map, session, eventType, "SYSTEM", session.getOwnerName(),
                        I18nUtil.getMessage("MobVac.close.expired"));
            }
        }, delayMs);
        session.setExpireTask(task);
    }

    /** 使用对象身份，避免过期定时器或异步回收误删同地图下一场。 */
    private static boolean detach(MobVacSession expected) {
        String key = sessionKey(expected.getWorldId(), expected.getChannelId(), expected.getMapId());
        AtomicBoolean removed = new AtomicBoolean();
        activeSessions.computeIfPresent(key, (k, current) -> {
            if (current != expected) return current;
            removed.set(true);
            return null;
        });
        if (!removed.get()) return false;
        expected.cancelExpireTask();
        return true;
    }

    private static boolean closeVac(MapleMap map, MobVacSession removed, String eventType, String actorType,
                                    String actorName, String notice) {
        synchronized (map) {
            if (getSession(map) != removed || !detach(removed)) return false;
            HuntManager.onOrbClosed(map, removed);
            map.broadcastMessage(MobVacPackets.inactiveState(map.getId()));
            if (notice != null && !notice.isBlank()) {
                map.broadcastMessage(PacketCreator.serverNotice(6, notice));
            }
        }
        MobVacStore.insertAuditLog(MobVacStore.AuditLogRow.builder()
                .eventType(eventType)
                .actorType(actorType)
                .accountId(removed.getOwnerAccountId())
                .characterId(removed.getOwnerCharId())
                .characterName(actorName == null ? removed.getOwnerName() : actorName)
                .channelId(removed.getChannelId())
                .mapId(removed.getMapId())
                .anchorX(removed.getAnchorX())
                .anchorY(removed.getAnchorY())
                .policySource(removed.getPolicySource())
                .durationMinutes(removed.getDurationMinutes())
                .result("OK")
                .reason(notice == null ? eventType : notice)
                .build());
        log.info(I18nUtil.getLogMessage("MobVac.close.log"),
                eventType, removed.getOwnerName(), removed.getChannelId(), removed.getMapId());
        return true;
    }

    /** 30 秒周期巡检：兜底清理挂机超时、开启者已不在图的幽灵会话与过期反外挂追踪器。 */
    private static void sweepActiveSessions() {
        for (MobVacSession session : new ArrayList<>(activeSessions.values())) {
            MapleMap map = resolveMap(session.getWorldId(), session.getChannelId(), session.getMapId());
            if (!session.inMap(map)) {
                detach(session);
                continue;
            }
            synchronized (map) {
                if (getSession(map) != session) continue;
                long nowMs = System.currentTimeMillis();
                long expiry = session.getExpireAtMs();
                int idleMinutes = globalConfig.getAfkTimeoutMinutes();
                Character owner = map.getCharacterById(session.getOwnerCharId());
                if (!session.heldBy(owner) || !currentVisit(map, owner, owner.getClient())) {
                    closeVac(map, session, "AUTO_CLOSE_LEAVE", "SYSTEM", session.getOwnerName(),
                            I18nUtil.getMessage("MobVac.close.leave", session.getOwnerName()));
                } else if (owner.getItemQuantity(ItemId.MOB_VAC_ORB, false) <= 0 || !permission(owner, globalConfig).allowed()) {
                    closeVac(map, session, "ADMIN_POLICY_REVOKE", "SYSTEM", owner.getName(),
                            I18nUtil.getMessage("MobVac.close.policyRevoked"));
                } else if (expiry > 0 && nowMs >= expiry) {
                    closeVac(map, session, "AUTO_CLOSE_EXPIRED", "SYSTEM", session.getOwnerName(),
                            I18nUtil.getMessage("MobVac.close.expired"));
                } else if (idleMinutes > 0 && nowMs - session.getLastActivityAtMs() >= idleMinutes * 60_000L) {
                    closeVac(map, session, "AUTO_CLOSE_AFK", "SYSTEM", session.getOwnerName(),
                            I18nUtil.getMessage("MobVac.close.afk", session.getOwnerName(), idleMinutes));
                }
            }
        }
        MobVacAntiCheatEngine.cleanupStaleTrackers();
    }

    private static MapleMap resolveMap(int worldId, int channelId, int mapId) {
        try {
            World world = Server.getInstance().getWorld(worldId);
            if (world == null) {
                return null;
            }
            Channel ch = world.getChannel(channelId);
            if (ch == null || ch.getMapFactory() == null) {
                return null;
            }
            return ch.getMapFactory().getMaps().get(mapId);
        } catch (Exception e) {
            return null;
        }
    }

    private static String formatPolicyDenyMessage(MobVacPolicyEngine.Decision d) {
        return switch (d.code()) {
            case DENY_DISABLED -> I18nUtil.getMessage("MobVac.deny.disabled");
            case DENY_BLACKLIST -> d.detailMessage().isEmpty()
                    ? I18nUtil.getMessage("MobVac.deny.blacklist")
                    : I18nUtil.getMessage("MobVac.deny.blacklistDetail", d.detailMessage());
            case DENY_WHITELIST_ONLY -> I18nUtil.getMessage("MobVac.deny.whitelistOnly");
            case DENY_GLOBAL_NOT_STARTED -> I18nUtil.getMessage("MobVac.deny.globalNotStarted", d.detailMessage());
            case DENY_GLOBAL_EXPIRED -> I18nUtil.getMessage("MobVac.deny.globalExpired", d.detailMessage());
            case DENY_PERSONAL_NOT_STARTED -> I18nUtil.getMessage("MobVac.deny.personalNotStarted", d.detailMessage());
            case DENY_PERSONAL_EXPIRED -> I18nUtil.getMessage("MobVac.deny.personalExpired", d.detailMessage());
            default -> I18nUtil.getMessage("MobVac.deny.disabled");
        };
    }

    private static void recordPlayerAudit(String eventType, Character chr, MapleMap map,
                                          int anchorX, int anchorY, String policySource,
                                          int durationMinutes, String result, String reason) {
        int accId = chr.getClient() == null ? 0 : chr.getClient().getAccID();
        int chId = chr.getClient() == null ? 0 : chr.getClient().getChannel();
        MobVacStore.insertAuditLog(MobVacStore.AuditLogRow.builder()
                .eventType(eventType)
                .actorType("PLAYER")
                .accountId(accId)
                .characterId(chr.getId())
                .characterName(chr.getName())
                .channelId(chId)
                .mapId(map == null ? 0 : map.getId())
                .anchorX(anchorX)
                .anchorY(anchorY)
                .policySource(policySource)
                .durationMinutes(durationMinutes)
                .result(result)
                .reason(reason)
                .build());
    }

    private static String ruleKey(String targetType, int targetId) {
        return targetType + ":" + targetId;
    }

    private static String sessionKey(int worldId, int channelId, int mapId) {
        return worldId + ":" + channelId + ":" + mapId;
    }
}
