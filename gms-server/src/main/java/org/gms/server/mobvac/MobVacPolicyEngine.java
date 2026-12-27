package org.gms.server.mobvac;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * 地图吸怪（聚灵磁珠）四层短路权限与期限裁决引擎（无副作用纯逻辑，便于完备单测）。
 *
 * <p>优先级关系（从高到低）：
 * <ol>
 *   <li><b>L1 全局总开关</b>：{@code globalEnabled == false} 时一票否决全服所有人（含白名单）。</li>
 *   <li><b>L2 个人黑名单（DENY）</b>：角色或账号任一命中生效中的 {@code DENY} 规则，直接拒绝（安全优先）。</li>
 *   <li><b>L3 个人白名单（ALLOW）</b>：角色规则优先于账号规则；可覆写时间窗（继承/自定义/不限期）与单次时长（继承/不限时/自定义）。</li>
 *   <li><b>L4 全局开放策略</b>：未命中个人规则时，{@code WHITELIST} 拒绝；{@code ALL} 校验全局时间窗并采用全局单次持续时长（0=不限时）。</li>
 * </ol>
 */
public final class MobVacPolicyEngine {

    public static final ZoneId SERVER_ZONE = ZoneId.of("Asia/Shanghai");
    public static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private MobVacPolicyEngine() {
    }

    /** 裁决状态码，用于审计日志与客户端精准文案提示。 */
    public enum Code {
        ALLOW,
        DENY_DISABLED,
        DENY_BLACKLIST,
        DENY_WHITELIST_ONLY,
        DENY_GLOBAL_NOT_STARTED,
        DENY_GLOBAL_EXPIRED,
        DENY_PERSONAL_NOT_STARTED,
        DENY_PERSONAL_EXPIRED
    }

    /**
     * 策略裁决结果。
     *
     * @param allowed              是否允许开启/继续运行
     * @param code                 裁决码
     * @param policySource         命中策略来源（GLOBAL / CHAR_ALLOW / ACCT_ALLOW / CHAR_DENY / ACCT_DENY / SYSTEM）
     * @param durationMinutes      本次生效单次持续时长（分钟，0=不限时）
     * @param windowEndAtMs        授权截止时间戳（毫秒，0=无截止日期限制）
     * @param effectiveExpireAtMs  本次开启的真实到期时间戳（毫秒，0=真正不限时；否则取单次时长与授权截止较早者）
     * @param detailMessage        附带说明（如黑名单原因或起止时间文本）
     */
    public record Decision(
            boolean allowed,
            Code code,
            String policySource,
            int durationMinutes,
            long windowEndAtMs,
            long effectiveExpireAtMs,
            String detailMessage
    ) {
    }

    /**
     * 对指定角色/账号在 {@code now} 时刻执行四层权限与期限裁决。
     *
     * @param global   全局配置快照
     * @param charRule 角色级个人规则（可为 null）
     * @param acctRule 账号级个人规则（可为 null）
     * @param now      当前服务端时间（Asia/Shanghai）
     * @return 裁决结果
     */
    public static Decision evaluate(MobVacGlobalConfig global,
                                    MobVacUserRule charRule,
                                    MobVacUserRule acctRule,
                                    LocalDateTime now) {
        MobVacGlobalConfig cfg = global == null ? MobVacGlobalConfig.defaults() : global.sanitized();
        LocalDateTime current = now == null ? LocalDateTime.now(SERVER_ZONE) : now;
        long nowMs = toEpochMs(current);

        // ---------- L1：全局总开关一票否决 ----------
        if (!cfg.isGlobalEnabled()) {
            return new Decision(false, Code.DENY_DISABLED, "GLOBAL", 0, 0L, 0L, "系统总开关已关闭");
        }

        // ---------- L2：个人黑名单（角色或账号任一生效即拒绝，安全优先） ----------
        if (isActiveDeny(charRule, current)) {
            return new Decision(false, Code.DENY_BLACKLIST, "CHAR_DENY", 0,
                    toEpochMs(charRule.getEndTime()), 0L, buildDenyDetail(charRule));
        }
        if (isActiveDeny(acctRule, current)) {
            return new Decision(false, Code.DENY_BLACKLIST, "ACCT_DENY", 0,
                    toEpochMs(acctRule.getEndTime()), 0L, buildDenyDetail(acctRule));
        }

        // ---------- L3：个人白名单（角色优先于账号） ----------
        MobVacUserRule activeAllow = null;
        String allowSource = null;
        if (isEnabledAllow(charRule)) {
            activeAllow = charRule;
            allowSource = "CHAR_ALLOW";
        } else if (isEnabledAllow(acctRule)) {
            activeAllow = acctRule;
            allowSource = "ACCT_ALLOW";
        }

        if (activeAllow != null) {
            boolean customWindow = MobVacUserRule.WINDOW_CUSTOM.equalsIgnoreCase(activeAllow.getWindowMode());
            LocalDateTime start = customWindow ? activeAllow.getStartTime() : cfg.getGlobalStartTime();
            LocalDateTime end = customWindow ? activeAllow.getEndTime() : cfg.getGlobalEndTime();

            if (start != null && current.isBefore(start)) {
                return new Decision(false,
                        customWindow ? Code.DENY_PERSONAL_NOT_STARTED : Code.DENY_GLOBAL_NOT_STARTED,
                        allowSource, 0, toEpochMs(end), 0L, formatTime(start));
            }
            if (end != null && !current.isBefore(end)) {
                return new Decision(false,
                        customWindow ? Code.DENY_PERSONAL_EXPIRED : Code.DENY_GLOBAL_EXPIRED,
                        allowSource, 0, toEpochMs(end), 0L, formatTime(end));
            }

            int durationMinutes = resolvePersonalDuration(activeAllow, cfg);
            long windowEndMs = toEpochMs(end);
            long effectiveExpireMs = computeEffectiveExpireMs(nowMs, durationMinutes, windowEndMs);
            return new Decision(true, Code.ALLOW, allowSource, durationMinutes, windowEndMs, effectiveExpireMs, "");
        }

        // ---------- L4：未命中个人规则 → 按全局开放模式与全局时间窗 ----------
        if (MobVacGlobalConfig.ACCESS_WHITELIST.equalsIgnoreCase(cfg.getAccessMode())) {
            return new Decision(false, Code.DENY_WHITELIST_ONLY, "GLOBAL", 0, 0L, 0L, "仅限白名单人员开启");
        }

        LocalDateTime gStart = cfg.getGlobalStartTime();
        LocalDateTime gEnd = cfg.getGlobalEndTime();
        if (gStart != null && current.isBefore(gStart)) {
            return new Decision(false, Code.DENY_GLOBAL_NOT_STARTED, "GLOBAL", 0, toEpochMs(gEnd), 0L, formatTime(gStart));
        }
        if (gEnd != null && !current.isBefore(gEnd)) {
            return new Decision(false, Code.DENY_GLOBAL_EXPIRED, "GLOBAL", 0, toEpochMs(gEnd), 0L, formatTime(gEnd));
        }

        int durationMinutes = Math.max(0, cfg.getGlobalDurationMinutes());
        long windowEndMs = toEpochMs(gEnd);
        long effectiveExpireMs = computeEffectiveExpireMs(nowMs, durationMinutes, windowEndMs);
        return new Decision(true, Code.ALLOW, "GLOBAL", durationMinutes, windowEndMs, effectiveExpireMs, "");
    }

    /**
     * 对已开启的会话在政策热更新后重算有效到期时间（保持原有开启时刻 {@code startedAtMs} 计算单次时长）。
     */
    public static long recomputeExpireAtMs(long startedAtMs, Decision decision) {
        if (decision == null || !decision.allowed()) {
            return 0L;
        }
        return computeEffectiveExpireMs(startedAtMs, decision.durationMinutes(), decision.windowEndAtMs());
    }

    private static boolean isActiveDeny(MobVacUserRule rule, LocalDateTime now) {
        if (rule == null || !rule.isEnabled() || !MobVacUserRule.MODE_DENY.equalsIgnoreCase(rule.getRuleMode())) {
            return false;
        }
        if (rule.getStartTime() != null && now.isBefore(rule.getStartTime())) {
            return false;
        }
        return rule.getEndTime() == null || now.isBefore(rule.getEndTime());
    }

    private static boolean isEnabledAllow(MobVacUserRule rule) {
        return rule != null && rule.isEnabled() && MobVacUserRule.MODE_ALLOW.equalsIgnoreCase(rule.getRuleMode());
    }

    private static int resolvePersonalDuration(MobVacUserRule rule, MobVacGlobalConfig cfg) {
        if (MobVacUserRule.DURATION_UNLIMITED.equalsIgnoreCase(rule.getDurationMode())) {
            return 0;
        }
        if (MobVacUserRule.DURATION_CUSTOM.equalsIgnoreCase(rule.getDurationMode())) {
            return Math.max(0, rule.getDurationMinutes());
        }
        return Math.max(0, cfg.getGlobalDurationMinutes());
    }

    private static long computeEffectiveExpireMs(long baseMs, int durationMinutes, long windowEndMs) {
        long durationExpireMs = durationMinutes > 0 ? baseMs + durationMinutes * 60_000L : 0L;
        if (durationExpireMs > 0L && windowEndMs > 0L) {
            return Math.min(durationExpireMs, windowEndMs);
        }
        return Math.max(durationExpireMs, windowEndMs);
    }

    private static String buildDenyDetail(MobVacUserRule rule) {
        StringBuilder sb = new StringBuilder();
        if (rule.getRemark() != null && !rule.getRemark().isBlank()) {
            sb.append(rule.getRemark().trim());
        }
        if (rule.getEndTime() != null) {
            if (!sb.isEmpty()) {
                sb.append("，");
            }
            sb.append("限制截止至 ").append(formatTime(rule.getEndTime()));
        }
        return sb.toString();
    }

    public static long toEpochMs(LocalDateTime ldt) {
        return ldt == null ? 0L : ldt.atZone(SERVER_ZONE).toInstant().toEpochMilli();
    }

    public static LocalDateTime fromEpochMs(long epochMs) {
        return epochMs <= 0L ? null : LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMs), SERVER_ZONE);
    }

    public static String formatTime(LocalDateTime ldt) {
        return ldt == null ? "" : ldt.format(TIME_FMT);
    }
}
