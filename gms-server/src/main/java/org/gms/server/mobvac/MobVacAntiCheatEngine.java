package org.gms.server.mobvac;

import com.alibaba.fastjson2.JSONObject;
import org.gms.client.Character;
import org.gms.client.autoban.AutobanFactory;
import org.gms.server.life.Monster;
import org.gms.server.maps.MapleMap;
import org.gms.util.I18nUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Point;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 第三方吸怪外挂服务端权威检测与分级封禁引擎。
 *
 * <p>覆盖四类核心非法吸怪手法（外挂修改客户端内存无法绕过服务端坐标权威）：
 * <ol>
 *   <li>{@code MOB_TELEPORT_VAC}：非合法吸怪态下伪造 MoveLife 单步大位移或非飞行怪向上跨平台瞬移；支持坐标回滚令外挂吸不动；</li>
 *   <li>{@code MOB_CLUSTER_VAC}：非合法吸怪态下 5 秒滑窗内多只远距普通怪高速汇聚到玩家身旁窄区；</li>
 *   <li>{@code MOB_RANGE_VAC}：本地假吸怪/隔空打怪（不发 MoveLife 仅改客户端渲染坐标并攻击远距目标）；</li>
 *   <li>{@code UNAUTHORIZED_VAC_SPAM}：服务端未开启/黑名单/无权限状态下恶意高频重放吸怪道具包。</li>
 * </ol>
 */
public final class MobVacAntiCheatEngine {
    private static final Logger log = LoggerFactory.getLogger(MobVacAntiCheatEngine.class);

    public static final String TYPE_TELEPORT = "MOB_TELEPORT_VAC";
    public static final String TYPE_CLUSTER = "MOB_CLUSTER_VAC";
    public static final String TYPE_RANGE = "MOB_RANGE_VAC";
    public static final String TYPE_UNAUTH_SPAM = "UNAUTHORIZED_VAC_SPAM";

    /** 怪物刚出生宽限时间（ms），防止首次同步坐标误报。 */
    private static final long SPAWN_GRACE_MS = 3_000L;
    /** 聚集异常滑动窗口（ms）。 */
    private static final long CLUSTER_WINDOW_MS = 5_000L;
    /** 越权高频重放滑动窗口（ms）与次数阈值。 */
    private static final long SPAM_WINDOW_MS = 10_000L;
    private static final int SPAM_THRESHOLD = 15;
    /** 常见合法全屏/全图大招技能（用于隔空打怪检测豁免）。 */
    private static final Set<Integer> FULL_MAP_SKILLS = Set.of(
            2121007, // 冰雷暴风雪
            2221007, // 火毒流星雨
            2321008, // 主教创世之破
            1221011, // 圣骑士天堂之锤
            1321007, // 黑骑士全屏类
            22171002, // 龙神火焰轮/全屏
            22181001, // 龙神黑暗迷雾
            4341002, // 双刀暴风
            5121010, // 冲锋队长时间静止
            5221004, // 船长速射
            3121004, // 神射手暴风
            3221007  // 箭神全图类
    );

    private static final Map<Integer, ScoreTracker> SCORE_TRACKERS = new ConcurrentHashMap<>();
    private static final Map<Integer, ClusterTracker> CLUSTER_TRACKERS = new ConcurrentHashMap<>();
    private static final Map<Integer, Deque<Long>> SPAM_TRACKERS = new ConcurrentHashMap<>();

    private MobVacAntiCheatEngine() {
    }

    /** 移动包检测结论。 */
    public record MoveInspectResult(boolean illegal, boolean shouldRollback, String detectType, int scoreDelta) {
        public static MoveInspectResult clean() {
            return new MoveInspectResult(false, false, "", 0);
        }
    }

    /** 纯算法单步位移判定结果（便于单元测试）。 */
    public record StepEval(boolean illegal, int distancePx, int upwardDy, int scoreDelta) {
    }

    private static final class ScoreEntry {
        final long timeMs;
        final int delta;

        ScoreEntry(long timeMs, int delta) {
            this.timeMs = timeMs;
            this.delta = delta;
        }
    }

    private static final class ScoreTracker {
        final Deque<ScoreEntry> entries = new ArrayDeque<>();

        synchronized int addAndSum(long nowMs, int delta, long windowMs) {
            prune(nowMs, windowMs);
            entries.addLast(new ScoreEntry(nowMs, delta));
            int sum = 0;
            for (ScoreEntry e : entries) {
                sum += e.delta;
            }
            return sum;
        }

        synchronized void clear() {
            entries.clear();
        }

        private void prune(long nowMs, long windowMs) {
            while (!entries.isEmpty() && nowMs - entries.peekFirst().timeMs > windowMs) {
                entries.removeFirst();
            }
        }
    }

    private static final class ClusterSample {
        final long timeMs;
        final int mobOid;
        final int toX;
        final int toY;

        ClusterSample(long timeMs, int mobOid, int toX, int toY) {
            this.timeMs = timeMs;
            this.mobOid = mobOid;
            this.toX = toX;
            this.toY = toY;
        }
    }

    private static final class ClusterTracker {
        int mapId;
        final Deque<ClusterSample> samples = new ArrayDeque<>();

        synchronized int recordAndCheck(int currentMapId, long nowMs, int mobOid, int toX, int toY, int threshold) {
            if (mapId != currentMapId) {
                mapId = currentMapId;
                samples.clear();
            }
            while (!samples.isEmpty() && nowMs - samples.peekFirst().timeMs > CLUSTER_WINDOW_MS) {
                samples.removeFirst();
            }
            samples.addLast(new ClusterSample(nowMs, mobOid, toX, toY));

            Set<Integer> distinctOids = new HashSet<>();
            int minX = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE;
            int minY = Integer.MAX_VALUE;
            int maxY = Integer.MIN_VALUE;
            for (ClusterSample s : samples) {
                distinctOids.add(s.mobOid);
                if (s.toX < minX) minX = s.toX;
                if (s.toX > maxX) maxX = s.toX;
                if (s.toY < minY) minY = s.toY;
                if (s.toY > maxY) maxY = s.toY;
            }
            if (distinctOids.size() >= threshold && (maxX - minX) <= 120 && (maxY - minY) <= 100) {
                int count = distinctOids.size();
                samples.clear();
                return count;
            }
            return 0;
        }
    }

    // ==================== 纯算法判定方法（单测直接调用） ====================

    /**
     * 评估单次 MoveLife 位移是否属于异常瞬移拉怪。
     */
    public static StepEval evaluateMoveStep(Point from, Point to, boolean flying, MobVacGlobalConfig cfg) {
        if (from == null || to == null || cfg == null) {
            return new StepEval(false, 0, 0, 0);
        }
        int dx = to.x - from.x;
        int dy = to.y - from.y;
        int dist = (int) Math.round(Math.hypot(dx, dy));
        // 坐标系 Y 向上为负：from.y - to.y > 0 表示怪物向上跃迁
        int upwardDy = from.y - to.y;

        boolean stepExceeded = dist > cfg.getMaxStepDistancePx();
        boolean upwardExceeded = !flying && upwardDy > cfg.getMaxUpwardJumpPx();
        if (!stepExceeded && !upwardExceeded) {
            return new StepEval(false, dist, upwardDy, 0);
        }
        int scoreDelta = (dist > (int) (cfg.getMaxStepDistancePx() * 1.8)
                || (!flying && upwardDy > (int) (cfg.getMaxUpwardJumpPx() * 1.8))) ? 2 : 1;
        return new StepEval(true, dist, upwardDy, scoreDelta);
    }

    /**
     * 评估未开吸怪时的单次攻击距离是否属于隔空假吸怪。
     */
    public static boolean isIllegalAttackDistance(Point attackerPos, Point mobPos, int skillId, MobVacGlobalConfig cfg) {
        if (attackerPos == null || mobPos == null || cfg == null) {
            return false;
        }
        if (isExemptSkill(skillId)) {
            return false;
        }
        int dist = (int) Math.round(Math.hypot(attackerPos.x - mobPos.x, attackerPos.y - mobPos.y));
        return dist > cfg.getRangeTolerancePx();
    }

    public static boolean isExemptSkill(int skillId) {
        if (skillId <= 0) {
            return false;
        }
        // 高版本 V 技能 / HEXA 技能 / 常见全屏大招直接豁免，避免误封
        return skillId >= 40000000 || FULL_MAP_SKILLS.contains(skillId);
    }

    // ==================== 服务端运行时钩子 ====================

    /**
     * 挂钩 {@code MoveLifeHandler}：检查单步瞬移吸怪与多怪高速非法汇聚。
     */
    public static MoveInspectResult inspectMoveLife(Character controller,
                                                    MapleMap map,
                                                    Monster mob,
                                                    Point fromPos,
                                                    Point toPos,
                                                    boolean usedMobTeleportSkill) {
        if (controller == null || map == null || mob == null || fromPos == null || toPos == null) {
            return MoveInspectResult.clean();
        }
        MobVacGlobalConfig cfg = MobVacManager.getGlobalConfig();
        if (!cfg.isAnticheatEnabled()) {
            return MoveInspectResult.clean();
        }
        if (cfg.isGmExempt() && controller.isGM()) {
            return MoveInspectResult.clean();
        }
        if (mob.isBoss() || mob.isFake() || mob.getStats() == null || mob.getStats().isFriendly()) {
            return MoveInspectResult.clean();
        }

        long nowMs = System.currentTimeMillis();
        if (usedMobTeleportSkill
                || nowMs - mob.getSpawnedAtMs() < SPAWN_GRACE_MS
                || nowMs < mob.getVacGraceUntilMs()
                || nowMs < mob.getSkillGraceUntilMs()) {
            return MoveInspectResult.clean();
        }

        MobVacSession session = MobVacManager.getSession(map);
        if (session != null) {
            // 合法吸怪期间：只要怪正移向锚点或在锚点允许半径内，一律豁免；
            // 若有人借合法吸怪开启时用外挂把怪瞬间拉往远离锚点的另一处，仍会落入下方位移校验。
            double oldDist = Math.hypot(fromPos.x - session.getAnchorX(), fromPos.y - session.getAnchorY());
            double newDist = Math.hypot(toPos.x - session.getAnchorX(), toPos.y - session.getAnchorY());
            if (newDist <= session.getGatherRadius() + 120 || newDist <= oldDist) {
                return MoveInspectResult.clean();
            }
        }

        // 1) 单步大位移 / 非飞行怪向上跨平台检测
        boolean flying = mob.getStats().movetype == 1;
        StepEval eval = evaluateMoveStep(fromPos, toPos, flying, cfg);
        if (eval.illegal()) {
            JSONObject evidence = new JSONObject();
            evidence.put("fromX", fromPos.x);
            evidence.put("fromY", fromPos.y);
            evidence.put("toX", toPos.x);
            evidence.put("toY", toPos.y);
            evidence.put("distancePx", eval.distancePx());
            evidence.put("upwardDy", eval.upwardDy());
            evidence.put("flying", flying);
            evidence.put("vacActive", session != null);
            Point chrPos = controller.getPosition();
            if (chrPos != null) {
                evidence.put("playerX", chrPos.x);
                evidence.put("playerY", chrPos.y);
            }
            recordAndEnforce(controller, map, TYPE_TELEPORT, mob.getId(), mob.getObjectId(),
                    fromPos.x, fromPos.y, toPos.x, toPos.y, eval.distancePx(),
                    eval.scoreDelta(), evidence, cfg, cfg.isRollbackIllegalMove());
            return new MoveInspectResult(true, cfg.isRollbackIllegalMove(), TYPE_TELEPORT, eval.scoreDelta());
        }

        // 2) 未开合法吸怪时的多怪异常汇聚检测（仅宽图触发，窄单平台图跳过防误封）
        if (session == null && map.getMapHorizontalSpan() >= 500 && controller.getPosition() != null) {
            Point pPos = controller.getPosition();
            double distToPlayerAfter = Math.hypot(toPos.x - pPos.x, toPos.y - pPos.y);
            double spawnDistToPlayer = mob.getInitialSpawnPos() == null
                    ? Math.hypot(fromPos.x - pPos.x, fromPos.y - pPos.y)
                    : Math.hypot(mob.getInitialSpawnPos().x - pPos.x, mob.getInitialSpawnPos().y - pPos.y);
            if (spawnDistToPlayer > 300.0 && distToPlayerAfter <= 140.0) {
                ClusterTracker tracker = CLUSTER_TRACKERS.computeIfAbsent(controller.getId(), k -> new ClusterTracker());
                int converged = tracker.recordAndCheck(map.getId(), nowMs, mob.getObjectId(),
                        toPos.x, toPos.y, cfg.getClusterMobThreshold());
                if (converged > 0) {
                    JSONObject evidence = new JSONObject();
                    evidence.put("convergedMobs", converged);
                    evidence.put("playerX", pPos.x);
                    evidence.put("playerY", pPos.y);
                    evidence.put("lastMobToX", toPos.x);
                    evidence.put("lastMobToY", toPos.y);
                    evidence.put("mapSpan", map.getMapHorizontalSpan());
                    recordAndEnforce(controller, map, TYPE_CLUSTER, mob.getId(), mob.getObjectId(),
                            fromPos.x, fromPos.y, toPos.x, toPos.y, (int) Math.round(spawnDistToPlayer),
                            2, evidence, cfg, false);
                    return new MoveInspectResult(true, false, TYPE_CLUSTER, 2);
                }
            }
        }
        return MoveInspectResult.clean();
    }

    /**
     * 挂钩 {@code AbstractDealDamageHandler}：拦截未开吸怪时的本地假吸怪/隔空打怪。
     *
     * @return {@code true} 放行本次伤害；{@code false} 拦截该异常目标的伤害
     */
    public static boolean inspectAttackDistance(Character attacker, MapleMap map, Monster target, int skillId) {
        if (attacker == null || map == null || target == null) {
            return true;
        }
        MobVacGlobalConfig cfg = MobVacManager.getGlobalConfig();
        if (!cfg.isAnticheatEnabled()) {
            return true;
        }
        if (cfg.isGmExempt() && attacker.isGM()) {
            return true;
        }
        if (MobVacManager.isMapVacActive(map)) {
            return true;
        }
        if (target.isBoss() || target.isFake() || target.getStats() == null || target.getStats().isFriendly()) {
            return true;
        }
        long nowMs = System.currentTimeMillis();
        if (nowMs - target.getSpawnedAtMs() < SPAWN_GRACE_MS || nowMs < target.getVacGraceUntilMs()) {
            return true;
        }
        Point aPos = attacker.getPosition();
        Point mPos = target.getPosition();
        if (!isIllegalAttackDistance(aPos, mPos, skillId, cfg)) {
            return true;
        }
        int dist = (int) Math.round(Math.hypot(aPos.x - mPos.x, aPos.y - mPos.y));
        JSONObject evidence = new JSONObject();
        evidence.put("skillId", skillId);
        evidence.put("attackerX", aPos.x);
        evidence.put("attackerY", aPos.y);
        evidence.put("mobX", mPos.x);
        evidence.put("mobY", mPos.y);
        evidence.put("distancePx", dist);
        evidence.put("tolerancePx", cfg.getRangeTolerancePx());
        recordAndEnforce(attacker, map, TYPE_RANGE, target.getId(), target.getObjectId(),
                aPos.x, aPos.y, mPos.x, mPos.y, dist, 1, evidence, cfg, false);
        return false;
    }

    /**
     * 记录无权/总开关关闭/黑名单状态下的吸怪道具重放；10 秒内超过 15 次触发安全告警与分级处置。
     */
    public static void recordUnauthorizedAttempt(Character chr, MapleMap map, String denyCode) {
        if (chr == null || map == null) {
            return;
        }
        MobVacGlobalConfig cfg = MobVacManager.getGlobalConfig();
        if (!cfg.isAnticheatEnabled() || (cfg.isGmExempt() && chr.isGM())) {
            return;
        }
        long nowMs = System.currentTimeMillis();
        Deque<Long> deque = SPAM_TRACKERS.computeIfAbsent(chr.getId(), k -> new ArrayDeque<>());
        int recentCount;
        synchronized (deque) {
            while (!deque.isEmpty() && nowMs - deque.peekFirst() > SPAM_WINDOW_MS) {
                deque.removeFirst();
            }
            deque.addLast(nowMs);
            recentCount = deque.size();
            if (recentCount < SPAM_THRESHOLD) {
                return;
            }
            deque.clear();
        }
        JSONObject evidence = new JSONObject();
        evidence.put("denyCode", denyCode);
        evidence.put("attemptsIn10s", recentCount);
        Point pos = chr.getPosition();
        int px = pos == null ? 0 : pos.x;
        int py = pos == null ? 0 : pos.y;
        recordAndEnforce(chr, map, TYPE_UNAUTH_SPAM, 0, 0, px, py, px, py, 0, 2, evidence, cfg, false);
    }

    /** 玩家下线时清理内存滑窗，防止内存残留。 */
    public static void clearPlayerState(int charId) {
        SCORE_TRACKERS.remove(charId);
        CLUSTER_TRACKERS.remove(charId);
        SPAM_TRACKERS.remove(charId);
    }

    private static void recordAndEnforce(Character chr,
                                         MapleMap map,
                                         String detectType,
                                         int mobId,
                                         int mobOid,
                                         int fromX,
                                         int fromY,
                                         int toX,
                                         int toY,
                                         int distancePx,
                                         int scoreDelta,
                                         JSONObject evidence,
                                         MobVacGlobalConfig cfg,
                                         boolean rollbackApplied) {
        long nowMs = System.currentTimeMillis();
        long windowMs = cfg.getScoreWindowSec() * 1000L;
        ScoreTracker tracker = SCORE_TRACKERS.computeIfAbsent(chr.getId(), k -> new ScoreTracker());
        int scoreTotal = tracker.addAndSum(nowMs, scoreDelta, windowMs);

        boolean thresholdReached = scoreTotal >= cfg.getScoreThreshold();
        String actionTaken = rollbackApplied ? "ROLLBACK" : "LOG";
        if (thresholdReached) {
            actionTaken = MobVacGlobalConfig.ACTION_LOG_ONLY.equals(cfg.getAnticheatAction())
                    ? "LOG"
                    : cfg.getAnticheatAction();
        }

        int accId = chr.getClient() == null ? 0 : chr.getClient().getAccID();
        int channelId = chr.getClient() == null ? 0 : chr.getClient().getChannel();
        MobVacStore.insertDetectLog(MobVacStore.DetectLogRow.builder()
                .detectType(detectType)
                .accountId(accId)
                .characterId(chr.getId())
                .characterName(chr.getName())
                .channelId(channelId)
                .mapId(map.getId())
                .mobId(mobId)
                .mobOid(mobOid)
                .fromX(fromX)
                .fromY(fromY)
                .toX(toX)
                .toY(toY)
                .distancePx(distancePx)
                .scoreDelta(scoreDelta)
                .scoreTotal(scoreTotal)
                .actionTaken(actionTaken)
                .evidenceJson(evidence.toJSONString())
                .build());

        log.warn(I18nUtil.getLogMessage("MobVac.anticheat.hit"),
                detectType, chr.getName(), chr.getId(), map.getId(), distancePx, scoreDelta, scoreTotal, actionTaken);

        if (!thresholdReached) {
            return;
        }

        String summary = detectType + " map=" + map.getId() + " dist=" + distancePx + " score=" + scoreTotal;
        AutobanFactory.MOB_VAC_HACK.alert(chr, summary);

        if (MobVacGlobalConfig.ACTION_BAN.equals(cfg.getAnticheatAction())) {
            tracker.clear();
            if (!AutobanFactory.MOB_VAC_HACK.isDisabled()) {
                AutobanFactory.MOB_VAC_HACK.autoban(chr, summary);
            } else {
                chr.autoBan("Autobanned for (MOB_VAC_HACK: " + summary + ")");
            }
        } else if (MobVacGlobalConfig.ACTION_KICK.equals(cfg.getAnticheatAction())) {
            tracker.clear();
            if (chr.getClient() != null) {
                chr.getClient().disconnect(false, false);
            }
        }
    }

    /** 清理长时间无活动的追踪器（供后台巡检周期调用）。 */
    public static void cleanupStaleTrackers() {
        if (SCORE_TRACKERS.size() > 4096) {
            long cutoff = System.currentTimeMillis() - 600_000L;
            Iterator<Map.Entry<Integer, ScoreTracker>> it = SCORE_TRACKERS.entrySet().iterator();
            while (it.hasNext()) {
                ScoreTracker st = it.next().getValue();
                synchronized (st) {
                    if (st.entries.isEmpty() || st.entries.peekLast().timeMs < cutoff) {
                        it.remove();
                    }
                }
            }
        }
    }
}
