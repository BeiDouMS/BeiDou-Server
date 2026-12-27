package org.gms.server.mobvac;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 聚灵磁珠（地图吸怪）全局配置与反第三方吸怪检测参数快照。
 * 对应数据库单行表 {@code mob_vac_global_config}（id = 1），支持一体化管理页面热修改。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MobVacGlobalConfig {

    public static final String ACCESS_ALL = "ALL";
    public static final String ACCESS_WHITELIST = "WHITELIST";

    public static final String ACTION_LOG_ONLY = "LOG_ONLY";
    public static final String ACTION_KICK = "KICK";
    public static final String ACTION_BAN = "BAN";

    // ---------- 全局开放策略 ----------
    /** L1 总熔断开关：false 时全服禁止开启并立刻中止所有运行中吸怪会话。 */
    @Builder.Default
    private boolean globalEnabled = true;

    /** 全局开放模式：ALL=全员按时间窗开放，WHITELIST=仅个人白名单开放。 */
    @Builder.Default
    private String accessMode = ACCESS_ALL;

    /** 全员开放开始时间（null 表示不限起始时间）。 */
    private LocalDateTime globalStartTime;

    /** 全员开放截止时间（null 表示永不过期）。 */
    private LocalDateTime globalEndTime;

    /** 全员单次使用持续时间（分钟）；0 表示不限时。 */
    @Builder.Default
    private int globalDurationMinutes = 0;

    // ---------- 聚怪行为与地图安全 ----------
    /** 锚点相对玩家面朝方向的前方水平偏移（px），防全图怪重合贴脸秒杀。 */
    @Builder.Default
    private int anchorOffsetX = 60;

    /** 聚怪活动半径（px），客户端控制器将普通怪约束在该半径内踱步。 */
    @Builder.Default
    private int gatherRadius = 80;

    /** 传送门禁区半径（px），小于该距离禁止开启吸怪防堵门秒杀。 */
    @Builder.Default
    private int portalSafeRadius = 180;

    /** 同角色开关防抖冷却（秒）。 */
    @Builder.Default
    private int toggleCooldownSec = 3;

    /** 开启者挂机超时自动解除（分钟），0 表示不启用挂机超时。 */
    @Builder.Default
    private int afkTimeoutMinutes = 15;

    /** 吸怪运行中若地图刷出精英怪或 Boss，是否立即自动中止。 */
    @Builder.Default
    private boolean abortOnEliteOrBoss = true;

    /** 额外禁止开启吸怪的地图 ID 列表（英文逗号分隔）。 */
    @Builder.Default
    private String forbiddenMapIds = "";

    // ---------- 第三方吸怪反作弊配置 ----------
    /** 反第三方吸怪检测总开关。 */
    @Builder.Default
    private boolean anticheatEnabled = true;

    /** 达到违规积分阈值后的处置策略：LOG_ONLY / KICK / BAN。 */
    @Builder.Default
    private String anticheatAction = ACTION_BAN;

    /** 检测到非法 MoveLife 瞬移拉怪时，是否回滚坐标拉回原位（让外挂吸不动）。 */
    @Builder.Default
    private boolean rollbackIllegalMove = true;

    /** 未开合法吸怪时，单次 MoveLife 允许的最大位移（px）。 */
    @Builder.Default
    private int maxStepDistancePx = 450;

    /** 未开合法吸怪时，非飞行怪单次允许的最大向上垂直跃迁（px）。 */
    @Builder.Default
    private int maxUpwardJumpPx = 220;

    /** 5 秒滑窗内多怪高速汇聚检测的最少怪数阈值。 */
    @Builder.Default
    private int clusterMobThreshold = 5;

    /** 未开合法吸怪时，非全屏技能攻击距离容差上限（px）。 */
    @Builder.Default
    private int rangeTolerancePx = 900;

    /** 违规积分滑动时间窗口（秒）。 */
    @Builder.Default
    private int scoreWindowSec = 120;

    /** 时间窗内累计违规积分触发处置的阈值。 */
    @Builder.Default
    private int scoreThreshold = 6;

    /** GM 角色是否豁免反外挂检测。 */
    @Builder.Default
    private boolean gmExempt = true;

    @Builder.Default
    private String updatedBy = "system";

    private LocalDateTime updatedAt;

    public static MobVacGlobalConfig defaults() {
        return MobVacGlobalConfig.builder().build();
    }

    /** 规范化并钳制输入参数，防止后台误填负数或非法枚举值导致运行异常。 */
    public MobVacGlobalConfig sanitized() {
        String normAccess = ACCESS_WHITELIST.equalsIgnoreCase(accessMode) ? ACCESS_WHITELIST : ACCESS_ALL;
        String normAction = ACTION_BAN;
        if (ACTION_LOG_ONLY.equalsIgnoreCase(anticheatAction)) {
            normAction = ACTION_LOG_ONLY;
        } else if (ACTION_KICK.equalsIgnoreCase(anticheatAction)) {
            normAction = ACTION_KICK;
        }
        return MobVacGlobalConfig.builder()
                .globalEnabled(globalEnabled)
                .accessMode(normAccess)
                .globalStartTime(globalStartTime)
                .globalEndTime(globalEndTime)
                .globalDurationMinutes(Math.max(0, Math.min(43200, globalDurationMinutes)))
                .anchorOffsetX(Math.max(0, Math.min(200, anchorOffsetX)))
                .gatherRadius(Math.max(20, Math.min(300, gatherRadius)))
                .portalSafeRadius(Math.max(0, Math.min(600, portalSafeRadius)))
                .toggleCooldownSec(Math.max(0, Math.min(300, toggleCooldownSec)))
                .afkTimeoutMinutes(Math.max(0, Math.min(1440, afkTimeoutMinutes)))
                .abortOnEliteOrBoss(abortOnEliteOrBoss)
                .forbiddenMapIds(forbiddenMapIds == null ? "" : forbiddenMapIds.trim())
                .anticheatEnabled(anticheatEnabled)
                .anticheatAction(normAction)
                .rollbackIllegalMove(rollbackIllegalMove)
                .maxStepDistancePx(Math.max(150, Math.min(2000, maxStepDistancePx)))
                .maxUpwardJumpPx(Math.max(100, Math.min(1200, maxUpwardJumpPx)))
                .clusterMobThreshold(Math.max(3, Math.min(30, clusterMobThreshold)))
                .rangeTolerancePx(Math.max(350, Math.min(3000, rangeTolerancePx)))
                .scoreWindowSec(Math.max(15, Math.min(3600, scoreWindowSec)))
                .scoreThreshold(Math.max(1, Math.min(100, scoreThreshold)))
                .gmExempt(gmExempt)
                .updatedBy(updatedBy == null || updatedBy.isBlank() ? "system" : updatedBy.trim())
                .updatedAt(updatedAt)
                .build();
    }

    /** 解析逗号分隔的额外禁图列表，容忍空格、中文逗号与换行。 */
    public Set<Integer> parseForbiddenMapIds() {
        if (forbiddenMapIds == null || forbiddenMapIds.isBlank()) {
            return Collections.emptySet();
        }
        Set<Integer> result = new LinkedHashSet<>();
        String[] parts = forbiddenMapIds.split("[,，\\s]+");
        for (String p : parts) {
            if (p == null || p.isBlank()) {
                continue;
            }
            try {
                int mapId = Integer.parseInt(p.trim());
                if (mapId > 0) {
                    result.add(mapId);
                }
            } catch (NumberFormatException ignored) {
                // 忽略非数字噪音，避免配置错误影响整套功能
            }
        }
        return Collections.unmodifiableSet(result);
    }
}
