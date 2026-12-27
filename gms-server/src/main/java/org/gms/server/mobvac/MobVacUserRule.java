package org.gms.server.mobvac;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 聚灵磁珠个人名单与差异化配置规则。
 * 对应数据库表 {@code mob_vac_user_rule}：
 * <ul>
 *   <li>支持按 {@code CHARACTER}（角色，优先）或 {@code ACCOUNT}（账号）绑定；</li>
 *   <li>支持 {@code ALLOW}（白名单/特权覆盖）与 {@code DENY}（黑名单禁用，安全优先）；</li>
 *   <li>白名单可独立配置时间窗（继承全局 / 自定义 / 永不过期）与单次持续时间（继承 / 不限时 / 自定义分钟）。</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MobVacUserRule {

    public static final String TARGET_CHARACTER = "CHARACTER";
    public static final String TARGET_ACCOUNT = "ACCOUNT";

    public static final String MODE_ALLOW = "ALLOW";
    public static final String MODE_DENY = "DENY";

    public static final String WINDOW_INHERIT = "INHERIT";
    public static final String WINDOW_CUSTOM = "CUSTOM";

    public static final String DURATION_INHERIT = "INHERIT";
    public static final String DURATION_UNLIMITED = "UNLIMITED";
    public static final String DURATION_CUSTOM = "CUSTOM";

    private Long id;

    /** CHARACTER / ACCOUNT */
    @Builder.Default
    private String targetType = TARGET_CHARACTER;

    /** 角色 ID 或账号 ID */
    private int targetId;

    /** 角色名或账号名快照（用于检索与展示） */
    @Builder.Default
    private String targetName = "";

    /** ALLOW / DENY */
    @Builder.Default
    private String ruleMode = MODE_ALLOW;

    /** 是否启用（false 时等价于无此规则，自动回落到全局裁决） */
    @Builder.Default
    private boolean enabled = true;

    /** 时间窗模式：INHERIT / CUSTOM */
    @Builder.Default
    private String windowMode = WINDOW_INHERIT;

    /** 个人生效开始时间（CUSTOM 白名单或定时黑名单，null 表示不限开始） */
    private LocalDateTime startTime;

    /** 个人生效截止时间（CUSTOM 白名单或定时黑名单，null 表示永不过期） */
    private LocalDateTime endTime;

    /** 单次持续时长模式：INHERIT / UNLIMITED / CUSTOM */
    @Builder.Default
    private String durationMode = DURATION_INHERIT;

    /** CUSTOM 时的个人单次持续分钟数（0 视同不限时） */
    @Builder.Default
    private int durationMinutes = 0;

    @Builder.Default
    private String remark = "";

    @Builder.Default
    private String createdBy = "system";

    @Builder.Default
    private String updatedBy = "system";

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** 规范化输入字段并做安全边界钳制。 */
    public MobVacUserRule sanitized() {
        String normTarget = TARGET_ACCOUNT.equalsIgnoreCase(targetType) ? TARGET_ACCOUNT : TARGET_CHARACTER;
        String normMode = MODE_DENY.equalsIgnoreCase(ruleMode) ? MODE_DENY : MODE_ALLOW;
        String normWindow = WINDOW_CUSTOM.equalsIgnoreCase(windowMode) ? WINDOW_CUSTOM : WINDOW_INHERIT;
        String normDur = DURATION_INHERIT;
        if (DURATION_UNLIMITED.equalsIgnoreCase(durationMode)) {
            normDur = DURATION_UNLIMITED;
        } else if (DURATION_CUSTOM.equalsIgnoreCase(durationMode)) {
            normDur = DURATION_CUSTOM;
        }
        return MobVacUserRule.builder()
                .id(id)
                .targetType(normTarget)
                .targetId(targetId)
                .targetName(targetName == null ? "" : targetName.trim())
                .ruleMode(normMode)
                .enabled(enabled)
                .windowMode(normWindow)
                .startTime(startTime)
                .endTime(endTime)
                .durationMode(normDur)
                .durationMinutes(Math.max(0, Math.min(43200, durationMinutes)))
                .remark(remark == null ? "" : remark.trim())
                .createdBy(createdBy == null || createdBy.isBlank() ? "system" : createdBy.trim())
                .updatedBy(updatedBy == null || updatedBy.isBlank() ? "system" : updatedBy.trim())
                .createdAt(createdAt)
                .updatedAt(updatedAt)
                .build();
    }
}
