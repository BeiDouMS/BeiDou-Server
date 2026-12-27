package org.gms.server.mobvac;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.gms.client.Character;
import org.gms.server.maps.MapleMap;

import java.awt.Point;
import java.lang.ref.WeakReference;
import java.util.concurrent.ScheduledFuture;

/**
 * 单个地图当前生效的聚灵磁珠（吸怪）运行时会话。
 * 同一地图同一时刻仅允许存在一个 {@link MobVacSession} 实例（同图互斥）。
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class MobVacSession {
    private int worldId;
    private int channelId;
    private int mapId;
    private String mapName;

    private int ownerAccountId;
    private int ownerCharId;
    private String ownerName;

    private int anchorX;
    private int anchorY;
    private int anchorFh;
    private int anchorFhMinX;
    private int anchorFhMaxX;
    private int anchorFhY1;
    private int anchorFhY2;
    private int gatherRadius;

    private String policySource;
    /** 本次策略分配的单次持续分钟数（0=不限时）。 */
    private int durationMinutes;
    private long startedAtMs;
    /** 真实到期时间戳（毫秒，0=不限时）。 */
    private volatile long expireAtMs;
    /** 开启者最近一次活跃时间戳（用于挂机超时自动解除）。 */
    private volatile long lastActivityAtMs;

    private transient volatile ScheduledFuture<?> expireTask;

    /** 不让同编号副本或同账号重新登录继承旧场，也不把整张地图挂在后台查询结果上。 */
    private record Visit(WeakReference<MapleMap> map, WeakReference<Character> owner) {}

    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private transient Visit visit;

    void bind(MapleMap map, Character owner) {
        visit = new Visit(new WeakReference<>(map), new WeakReference<>(owner));
    }

    boolean inMap(MapleMap map) {
        return map != null && visit != null && visit.map().get() == map;
    }

    boolean heldBy(Character owner) {
        return owner != null && visit != null && visit.owner().get() == owner && ownerCharId == owner.getId();
    }

    /** 返回剩余秒数：-1=不限时，0=已到期，>0=剩余秒数。 */
    public int remainingSeconds(long nowMs) {
        long exp = expireAtMs;
        if (exp <= 0L) {
            return -1;
        }
        long diff = exp - nowMs;
        return diff <= 0L ? 0 : (int) Math.min(Integer.MAX_VALUE, (diff + 999L) / 1000L);
    }

    /** 每次返回独立坐标，存量、复活、移动校正共用同一个脚点。 */
    public Point anchorPoint() {
        return new Point(anchorX, anchorY);
    }

    /** 换点不是续费。保留首次使用时刻、原有截止时间及空闲计时，只能按当前策略提前截止。 */
    MobVacSession relocated(MobVacMapValidator.SafeAnchor anchor, MobVacPolicyEngine.Decision policy,
                            int radius, long nowMs) {
        if (anchor == null || policy == null || !policy.allowed()) return null;
        long end = MobVacPolicyEngine.recomputeExpireAtMs(startedAtMs, policy);
        if (expireAtMs > 0 && (end == 0 || end > expireAtMs)) end = expireAtMs;
        if (end > 0 && end <= nowMs) return null;
        return toBuilder().expireTask(null).expireAtMs(end)
                .anchorX(anchor.x()).anchorY(anchor.y()).anchorFh(anchor.fhId())
                .anchorFhMinX(anchor.fhMinX()).anchorFhMaxX(anchor.fhMaxX())
                .anchorFhY1(anchor.fhY1()).anchorFhY2(anchor.fhY2())
                .gatherRadius(radius).durationMinutes(policy.durationMinutes()).policySource(policy.policySource())
                .build();
    }

    public void cancelExpireTask() {
        ScheduledFuture<?> task = expireTask;
        if (task != null) {
            task.cancel(false);
            expireTask = null;
        }
    }
}
