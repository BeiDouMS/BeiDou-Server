package org.gms.server.mobvac;

import org.gms.client.Character;
import org.gms.reincarnation.ReincarnationMapRules;
import org.gms.server.life.Monster;
import org.gms.server.life.SpawnPoint;
import org.gms.server.maps.Foothold;
import org.gms.server.maps.FootholdTree;
import org.gms.server.maps.MapleMap;
import org.gms.server.maps.MiniDungeonInfo;
import org.gms.server.maps.Portal;
import org.gms.server.wildboss.WildBossDefinitions;

import java.awt.Point;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * 聚灵磁珠（地图吸怪）地图准入、三层 Boss/精英拦截、安全锚点与目标怪物过滤校验器。
 */
public final class MobVacMapValidator {

    /** 轮回石碑召唤物 ID，绝不参与吸怪移动。 */
    public static final int REINCARNATION_MOB_ID = 9990026;

    /** WildBossDefinitions 托管的所有野外 Boss 地图 ID 集合（静态缓存，O(1) 判定）。 */
    private static final Set<Integer> WILD_BOSS_MAPS;

    static {
        Set<Integer> maps = new HashSet<>();
        for (WildBossDefinitions.Def def : WildBossDefinitions.all()) {
            maps.add(def.mapId());
        }
        WILD_BOSS_MAPS = Collections.unmodifiableSet(maps);
    }

    private MobVacMapValidator() {
    }

    public enum RejectCode {
        OK,
        NOT_WILD_FIELD,
        FORBIDDEN_MAP,
        NO_SPAWN_POINTS,
        HAS_BOSS_OR_ELITE,
        INVALID_POSITION,
        TOO_CLOSE_TO_PORTAL
    }

    public record MapCheckResult(boolean allowed, RejectCode code, String i18nKey, String detail) {
        public static MapCheckResult ok() {
            return new MapCheckResult(true, RejectCode.OK, "", "");
        }

        public static MapCheckResult fail(RejectCode code, String i18nKey, String detail) {
            return new MapCheckResult(false, code, i18nKey, detail);
        }
    }

    public record SafeAnchor(int x, int y, int fhId, int fhMinX, int fhMaxX, int fhY1, int fhY2) {
    }

    public static boolean isWildBossMap(int mapId) {
        return WILD_BOSS_MAPS.contains(mapId);
    }

    /**
     * 纯标志位地图准入校验（供单元测试与运行时共用）。
     */
    public static MapCheckResult validateMapFlags(
            int mapId,
            boolean channelMainMap,
            boolean town,
            boolean eventMap,
            boolean hasEventInstance,
            int fieldType,
            int timeLimit,
            int fixedMobCapacity,
            boolean allowSummons,
            boolean miniDungeon,
            boolean hasNormalSpawnPoint,
            boolean hasBossSpawnPoint,
            boolean hasLiveBossOrElite,
            Set<Integer> extraForbiddenMaps) {

        if (extraForbiddenMaps != null && extraForbiddenMaps.contains(mapId)) {
            return MapCheckResult.fail(RejectCode.FORBIDDEN_MAP, "MobVac.deny.forbiddenMap", "extraForbidden:" + mapId);
        }
        if (!ReincarnationMapRules.isMapAllowed(mapId)) {
            return MapCheckResult.fail(RejectCode.FORBIDDEN_MAP, "MobVac.deny.forbiddenMap", "ruleForbidden:" + mapId);
        }
        if (!channelMainMap || town || eventMap || hasEventInstance
                || fieldType != 0 || timeLimit > 0 || fixedMobCapacity >= 0
                || !allowSummons || miniDungeon) {
            return MapCheckResult.fail(RejectCode.NOT_WILD_FIELD, "MobVac.deny.notWildField", "map:" + mapId);
        }
        // 三层 Boss / 精英拦截：野外 Boss 托管表 + 原生 Boss 刷怪点 + 当前场上存活 Boss/精英
        if (isWildBossMap(mapId) || hasBossSpawnPoint || hasLiveBossOrElite) {
            return MapCheckResult.fail(RejectCode.HAS_BOSS_OR_ELITE, "MobVac.deny.bossOrElite", "map:" + mapId);
        }
        if (!hasNormalSpawnPoint) {
            return MapCheckResult.fail(RejectCode.NO_SPAWN_POINTS, "MobVac.deny.noMobs", "map:" + mapId);
        }
        return MapCheckResult.ok();
    }

    /** 对真实 {@link MapleMap} 执行全量地图准入与 Boss/精英三层校验。 */
    public static MapCheckResult validateMap(MapleMap map, MobVacGlobalConfig config) {
        if (map == null) {
            return MapCheckResult.fail(RejectCode.NOT_WILD_FIELD, "MobVac.deny.notWildField", "nullMap");
        }
        int mapId = map.getId();
        boolean channelMainMap = map.getChannelServer() != null
                && map.getChannelServer().getMapFactory() != null
                && map.getChannelServer().getMapFactory().getMaps().get(mapId) == map;

        boolean hasBossSpawn = false;
        boolean hasNormalSpawn = false;
        for (SpawnPoint sp : map.getAllMonsterSpawnSnapshot()) {
            if (sp.isBossSpawn() || WildBossDefinitions.isManagedMob(sp.getMonsterId())) {
                hasBossSpawn = true;
            } else if (sp.getMobTime() >= 0) {
                hasNormalSpawn = true;
            }
        }

        boolean hasLiveBossOrElite = false;
        for (Monster mob : map.getAllMonsters()) {
            if (mob == null || !mob.isAlive() || mob.isFake()) {
                continue;
            }
            if (mob.isBoss() || mob.isElite() || WildBossDefinitions.isManagedMob(mob.getId())) {
                hasLiveBossOrElite = true;
                break;
            }
        }

        return validateMapFlags(
                mapId,
                channelMainMap,
                map.isTown(),
                map.isEventMap(),
                map.getEventInstance() != null,
                map.getFieldType(),
                map.getTimeLimit(),
                map.getFixedMobCapacity(),
                map.isAllowSummons(),
                MiniDungeonInfo.isDungeonMap(mapId),
                hasNormalSpawn,
                hasBossSpawn,
                hasLiveBossOrElite,
                config == null ? Collections.emptySet() : config.parseForbiddenMapIds()
        );
    }

    /** 手动和挂机共用服务端收到的脚下位置。旧版朝向偏移量不再移动聚怪点。 */
    public static SafeAnchor computeSafeAnchor(MapleMap map, Character chr, MobVacGlobalConfig config) {
        return map == null || chr == null ? null
                : standingAnchor(map.getFootholds(), chr.getPosition(), chr.getStance());
    }

    static SafeAnchor standingAnchor(FootholdTree tree, Point pos, int stance) {
        // 083 移动姿态最低位为朝向。刚入图可能尚无移动帧，仍须校验实地落脚点。
        int pose = stance & ~1;
        if (tree == null || pos == null || (pose != 0 && pose != 2 && pose != 4 && pose != 8)
                || pos.x != (short) pos.x || pos.y != (short) pos.y) {
            return null;
        }
        Foothold fh = tree.findBelow(new Point(pos.x, pos.y - 1));
        // 与 HuntFooting 一致。斜坡投影截断和取整差一像素时，只补查这一像素。
        if (fh == null || fh.isWall() || groundY(fh, pos.x) > pos.y + 1) {
            Foothold edge = tree.findBelow(new Point(pos.x, pos.y - 2));
            if (edge != null && !edge.isWall() && groundY(edge, pos.x) == pos.y - 1) fh = edge;
        }
        if (fh == null || fh.getId() <= 0 || fh.getId() > 0xffff
                || fh.getX1() >= fh.getX2() || pos.x < fh.getX1() || pos.x > fh.getX2()) {
            return null;
        }
        int y = groundY(fh, pos.x);
        if (y != (short) y || Math.abs(pos.y - y) > 4) return null;
        Point foot = new Point(pos.x, y);
        if (tree.findWall(foot, foot) != null) return null;
        return new SafeAnchor(pos.x, y, fh.getId(), fh.getX1(), fh.getX2(), fh.getY1(), fh.getY2());
    }

    private static int groundY(Foothold floor, int x) {
        return interpolateY(x, floor.getX1(), floor.getX2(), floor.getY1(), floor.getY2());
    }

    /** 检查锚点或玩家位置是否落入任意传送门安全禁区（防进图堵门秒杀）。 */
    public static boolean isTooCloseToPortal(MapleMap map, Point pos, int safeRadiusPx) {
        if (map == null || pos == null || safeRadiusPx <= 0) {
            return false;
        }
        Collection<Portal> portals = map.getPortalsSnapshot();
        if (portals == null || portals.isEmpty()) {
            return false;
        }
        long rSq = (long) safeRadiusPx * safeRadiusPx;
        for (Portal portal : portals) {
            if (portal == null || portal.getPosition() == null) {
                continue;
            }
            // 仅校验可传送或出生点类型的门（target != 999999999 或名称为 sp）
            if (portal.getTargetMapId() == 999999999 && !"sp".equalsIgnoreCase(portal.getName())) {
                continue;
            }
            long dx = pos.x - portal.getPosition().x;
            long dy = pos.y - portal.getPosition().y;
            if (dx * dx + dy * dy < rSq) {
                return true;
            }
        }
        return false;
    }

    /** 判断怪物是否允许被聚灵磁珠聚拢与重定向刷新。 */
    public static boolean isEligibleMob(Monster mob) {
        if (mob == null || !mob.isAlive() || mob.isFake()) {
            return false;
        }
        if (mob.getId() == REINCARNATION_MOB_ID) {
            return false;
        }
        if (mob.isBoss() || mob.isElite() || WildBossDefinitions.isManagedMob(mob.getId())) {
            return false;
        }
        if (mob.getStats() == null || mob.getStats().isFriendly()) {
            return false;
        }
        // 排除不可移动/固定类怪物（如机关/木桩/图腾）及父子分裂休眠怪
        if (!mob.getStats().isMobile()) {
            return false;
        }
        return mob.getSpawnEffect() != -3;
    }

    private static int interpolateY(int x, int minX, int maxX, int y1, int y2) {
        if (maxX <= minX || y1 == y2) {
            return y1;
        }
        return y1 + (int) Math.round((double) (x - minX) * (y2 - y1) / (maxX - minX));
    }
}
