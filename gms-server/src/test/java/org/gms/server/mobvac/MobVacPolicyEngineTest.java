package org.gms.server.mobvac;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class MobVacPolicyEngineTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 26, 20, 0, 0);

    @Test
    void l1MasterSwitchOverridesPersonalAllow() {
        MobVacGlobalConfig cfg = MobVacGlobalConfig.builder().globalEnabled(false).build();
        MobVacUserRule charAllow = MobVacUserRule.builder()
                .targetType(MobVacUserRule.TARGET_CHARACTER)
                .targetId(1001)
                .ruleMode(MobVacUserRule.MODE_ALLOW)
                .enabled(true)
                .windowMode(MobVacUserRule.WINDOW_CUSTOM)
                .durationMode(MobVacUserRule.DURATION_UNLIMITED)
                .build();

        MobVacPolicyEngine.Decision d = MobVacPolicyEngine.evaluate(cfg, charAllow, null, NOW);
        assertFalse(d.allowed());
        assertEquals(MobVacPolicyEngine.Code.DENY_DISABLED, d.code());
    }

    @Test
    void l2BlacklistOverridesAllAndAllow() {
        MobVacGlobalConfig cfg = MobVacGlobalConfig.builder()
                .globalEnabled(true)
                .accessMode(MobVacGlobalConfig.ACCESS_ALL)
                .build();
        MobVacUserRule charAllow = MobVacUserRule.builder()
                .targetType(MobVacUserRule.TARGET_CHARACTER)
                .targetId(1001)
                .ruleMode(MobVacUserRule.MODE_ALLOW)
                .enabled(true)
                .build();
        MobVacUserRule acctDeny = MobVacUserRule.builder()
                .targetType(MobVacUserRule.TARGET_ACCOUNT)
                .targetId(10)
                .ruleMode(MobVacUserRule.MODE_DENY)
                .enabled(true)
                .endTime(NOW.plusDays(1))
                .remark("涉嫌违规")
                .build();

        MobVacPolicyEngine.Decision d = MobVacPolicyEngine.evaluate(cfg, charAllow, acctDeny, NOW);
        assertFalse(d.allowed());
        assertEquals(MobVacPolicyEngine.Code.DENY_BLACKLIST, d.code());
        assertEquals("ACCT_DENY", d.policySource());
        assertTrue(d.detailMessage().contains("涉嫌违规"));

        // 黑名单到期后不再拦截，转由白名单放行
        MobVacPolicyEngine.Decision afterExpire = MobVacPolicyEngine.evaluate(cfg, charAllow, acctDeny, NOW.plusDays(2));
        assertTrue(afterExpire.allowed());
        assertEquals("CHAR_ALLOW", afterExpire.policySource());
    }

    @Test
    void l3PersonalAllowOverridesGlobalModeWindowAndUnlimitedDuration() {
        MobVacGlobalConfig cfg = MobVacGlobalConfig.builder()
                .globalEnabled(true)
                .accessMode(MobVacGlobalConfig.ACCESS_WHITELIST)
                .globalStartTime(NOW.plusDays(5))
                .globalDurationMinutes(30)
                .build();
        MobVacUserRule acctAllow = MobVacUserRule.builder()
                .targetType(MobVacUserRule.TARGET_ACCOUNT)
                .targetId(10)
                .ruleMode(MobVacUserRule.MODE_ALLOW)
                .enabled(true)
                .windowMode(MobVacUserRule.WINDOW_CUSTOM)
                .durationMode(MobVacUserRule.DURATION_CUSTOM)
                .durationMinutes(60)
                .build();
        MobVacUserRule charAllow = MobVacUserRule.builder()
                .targetType(MobVacUserRule.TARGET_CHARACTER)
                .targetId(1001)
                .ruleMode(MobVacUserRule.MODE_ALLOW)
                .enabled(true)
                .windowMode(MobVacUserRule.WINDOW_CUSTOM)
                .startTime(NOW.minusHours(1))
                .endTime(null) // 个人永不过期
                .durationMode(MobVacUserRule.DURATION_UNLIMITED)
                .build();

        // 角色白名单优先于账号白名单，且单次不限时 + 永不过期 → effectiveExpireAtMs == 0
        MobVacPolicyEngine.Decision d = MobVacPolicyEngine.evaluate(cfg, charAllow, acctAllow, NOW);
        assertTrue(d.allowed());
        assertEquals("CHAR_ALLOW", d.policySource());
        assertEquals(0, d.durationMinutes());
        assertEquals(0L, d.effectiveExpireAtMs());

        // 角色规则停用后回落到账号白名单（60分钟）
        charAllow.setEnabled(false);
        MobVacPolicyEngine.Decision fallback = MobVacPolicyEngine.evaluate(cfg, charAllow, acctAllow, NOW);
        assertTrue(fallback.allowed());
        assertEquals("ACCT_ALLOW", fallback.policySource());
        assertEquals(60, fallback.durationMinutes());
        assertTrue(fallback.effectiveExpireAtMs() > MobVacPolicyEngine.toEpochMs(NOW));
    }

    @Test
    void l4GlobalWhitelistAndWindowDurationIntersection() {
        MobVacGlobalConfig wl = MobVacGlobalConfig.builder()
                .globalEnabled(true)
                .accessMode(MobVacGlobalConfig.ACCESS_WHITELIST)
                .build();
        assertEquals(MobVacPolicyEngine.Code.DENY_WHITELIST_ONLY,
                MobVacPolicyEngine.evaluate(wl, null, null, NOW).code());

        // 全员开放：单次 60 分钟，但全局截止只剩 15 分钟 → 实际到期取较早者（15分钟后）
        LocalDateTime endIn15m = NOW.plusMinutes(15);
        MobVacGlobalConfig allCfg = MobVacGlobalConfig.builder()
                .globalEnabled(true)
                .accessMode(MobVacGlobalConfig.ACCESS_ALL)
                .globalStartTime(NOW.minusHours(1))
                .globalEndTime(endIn15m)
                .globalDurationMinutes(60)
                .build();

        MobVacPolicyEngine.Decision d = MobVacPolicyEngine.evaluate(allCfg, null, null, NOW);
        assertTrue(d.allowed());
        assertEquals("GLOBAL", d.policySource());
        assertEquals(MobVacPolicyEngine.toEpochMs(endIn15m), d.effectiveExpireAtMs());

        // 过截止时间后拒绝
        MobVacPolicyEngine.Decision expired = MobVacPolicyEngine.evaluate(allCfg, null, null, endIn15m.plusSeconds(1));
        assertFalse(expired.allowed());
        assertEquals(MobVacPolicyEngine.Code.DENY_GLOBAL_EXPIRED, expired.code());
    }
}
