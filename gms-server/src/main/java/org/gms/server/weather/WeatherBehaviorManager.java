package org.gms.server.weather;

import lombok.extern.slf4j.Slf4j;
import org.gms.dao.entity.WeatherBehaviorRuleDO;
import org.gms.dao.mapper.WeatherBehaviorRuleMapper;
import org.gms.manager.ServerManager;
import org.gms.server.life.Element;
import org.gms.util.I18nUtil;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 天气系统 3.0 行为与全职业战斗倍率快照管理器。
 *
 * <p>采用 volatile 不可变快照 + synchronized reload，战斗与刷怪热路径零 DB 访问。
 * 当数据库尚未迁移或表为空时，自动回退到内置轻度沉浸默认值，绝不阻塞启动或战斗。
 */
@Slf4j
public final class WeatherBehaviorManager {
    /** 天空 0..8 之外的夜晚叠加层键。 */
    public static final int SKY_NIGHT_OVERLAY = 9;

    /** 环境微状态编码（与客户端 WeatherTypes.h WeatherStatus 对齐）。 */
    public static final int STATUS_NONE = 0;
    public static final int STATUS_WET = 1;
    public static final int STATUS_CHILL = 2;
    public static final int STATUS_SAND = 3;
    public static final int STATUS_NIGHT_ALERT = 4;
    public static final int STATUS_SUN_VITAL = 5;

    /** 0x374A 开关标志位。 */
    public static final int EFF_FLAG_OUTDOOR = 0x01;
    public static final int EFF_FLAG_NOCTURNAL = 0x02;
    public static final int EFF_FLAG_SLIP = 0x04;
    public static final int EFF_FLAG_WIND = 0x08;
    public static final int EFF_FLAG_IDLE_ACTION = 0x10;
    public static final int EFF_FLAG_LIGHTNING_WARN = 0x20;

    private static final AtomicInteger VERSION = new AtomicInteger(1);
    private static volatile Map<Integer, Rule> rules = buildDefaultRules();
    private static volatile boolean loaded = false;

    private WeatherBehaviorManager() {
    }

    /** 不可变单行规则快照。 */
    public record Rule(
            int skyId,
            double physMeleeMul,
            double physRangedMul,
            double windRangedDelta,
            double mobSpeedMul,
            double mobAggroMul,
            double playerDmgTakenMul,
            double expMul,
            double dropMul,
            int statusCode,
            double slipScale,
            double windScale
    ) {
        public static final Rule NEUTRAL = new Rule(0, 1.0, 1.0, 0.0, 1.0, 1.0, 1.0, 1.0, 1.0, 0, 1.0, 1.0);
    }

    /** 某张地图当前综合生效结果（天空 × 夜晚叠加）。 */
    public record EffectiveBehavior(
            boolean outdoor,
            boolean nocturnal,
            double physMeleeMul,
            double physRangedMul,
            double windRangedDelta,
            double mobSpeedMul,
            double mobAggroMul,
            double playerDmgTakenMul,
            double expMul,
            double dropMul,
            int statusCode,
            double slipScale,
            double windScale,
            int flags,
            String hudSummary
    ) {
        public static final EffectiveBehavior INDOOR = new EffectiveBehavior(
                false, false, 1.0, 1.0, 0.0, 1.0, 1.0, 1.0, 1.0, 1.0,
                STATUS_NONE, 0.0, 0.0, 0, "");
    }

    private static WeatherBehaviorRuleMapper mapper() {
        return ServerManager.getApplicationContext().getBean(WeatherBehaviorRuleMapper.class);
    }

    /** 启动或后台保存后原子重载规则快照，并递增协议版本号。 */
    public static synchronized void reload() {
        Map<Integer, Rule> next = new HashMap<>(buildDefaultRules());
        try {
            List<WeatherBehaviorRuleDO> rows = mapper().selectAll();
            if (rows != null && !rows.isEmpty()) {
                for (WeatherBehaviorRuleDO row : rows) {
                    if (row == null || row.getSkyId() == null) {
                        continue;
                    }
                    int sky = row.getSkyId();
                    if (sky < 0 || sky > SKY_NIGHT_OVERLAY) {
                        continue;
                    }
                    if (row.getEnabled() != null && row.getEnabled() == 0) {
                        next.put(sky, Rule.NEUTRAL);
                        continue;
                    }
                    next.put(sky, new Rule(
                            sky,
                            clamp(row.getPhysMeleeMul(), 0.75, 1.35, 1.0),
                            clamp(row.getPhysRangedMul(), 0.75, 1.35, 1.0),
                            clamp(row.getWindRangedDelta(), 0.0, 0.20, 0.0),
                            clamp(row.getMobSpeedMul(), 0.80, 1.25, 1.0),
                            clamp(row.getMobAggroMul(), 0.80, 1.30, 1.0),
                            clamp(row.getPlayerDmgTakenMul(), 0.75, 1.35, 1.0),
                            clamp(row.getExpMul(), 0.80, 1.50, 1.0),
                            clamp(row.getDropMul(), 0.80, 1.50, 1.0),
                            row.getStatusCode() == null ? STATUS_NONE : Math.max(0, Math.min(5, row.getStatusCode())),
                            clamp(row.getSlipScale(), 0.0, 1.50, 1.0),
                            clamp(row.getWindScale(), 0.0, 1.50, 1.0)
                    ));
                }
            }
            rules = Collections.unmodifiableMap(next);
            loaded = true;
            VERSION.incrementAndGet();
            log.info(I18nUtil.getLogMessage("Weather.behavior.loaded", next.size(), VERSION.get()));
        } catch (Exception e) {
            // DB 尚未建表或重启中：保留默认/旧快照，绝不阻塞游戏服
            log.warn(I18nUtil.getLogMessage("Weather.behavior.failure"), e);
        }
    }

    public static void ensureLoaded() {
        if (!loaded) {
            reload();
        }
    }

    public static int version() {
        return VERSION.get();
    }

    /** 受击热路径只读倍率，避免为每次仇恨更新格式化 HUD 文本。 */
    static double aggroForSky(int sky, boolean night) {
        Map<Integer, Rule> snapshot = rules;
        Rule base = snapshot.getOrDefault(sky, Rule.NEUTRAL);
        Rule overlay = night ? snapshot.getOrDefault(SKY_NIGHT_OVERLAY, Rule.NEUTRAL) : Rule.NEUTRAL;
        return aggroScale(base, overlay);
    }

    private static double aggroScale(Rule base, Rule overlay) {
        return clampVal(base.mobAggroMul() * overlay.mobAggroMul(), 0.80, 1.30);
    }

    /** 计算指定地图当前综合生效的行为/战斗参数。室内地图返回 INDOOR（零影响）。 */
    public static EffectiveBehavior effectiveForMap(int mapId) {
        if (!WeatherMapVisibility.hasVisibleSky(mapId)) {
            return EffectiveBehavior.INDOOR;
        }
        final int sky = WeatherService.skyForMap(mapId);
        final boolean night = WeatherService.isNight();
        final var snapshot = rules;
        final Rule base = snapshot.getOrDefault(sky, Rule.NEUTRAL);
        final Rule nightRule = night ? snapshot.getOrDefault(SKY_NIGHT_OVERLAY, Rule.NEUTRAL) : Rule.NEUTRAL;

        final double physMelee = clampVal(base.physMeleeMul() * nightRule.physMeleeMul(), 0.75, 1.35);
        final double physRanged = clampVal(base.physRangedMul() * nightRule.physRangedMul(), 0.75, 1.35);
        final double windDelta = clampVal(base.windRangedDelta(), 0.0, 0.20);
        final double mobSpeed = clampVal(base.mobSpeedMul() * nightRule.mobSpeedMul(), 0.80, 1.25);
        final double mobAggro = aggroScale(base, nightRule);
        final double dmgTaken = clampVal(base.playerDmgTakenMul() * nightRule.playerDmgTakenMul(), 0.75, 1.35);
        final double expMul = clampVal(base.expMul() * nightRule.expMul(), 0.80, 1.50);
        final double dropMul = clampVal(base.dropMul() * nightRule.dropMul(), 0.80, 1.50);
        final double slipScale = clampVal(base.slipScale() * nightRule.slipScale(), 0.0, 1.50);
        final double windScale = clampVal(base.windScale() * nightRule.windScale(), 0.0, 1.50);

        // 主导状态：恶劣天气状态优先于普通夜晚/暖阳
        int status = base.statusCode();
        if (night && (status == STATUS_NONE || status == STATUS_SUN_VITAL)) {
            status = nightRule.statusCode() != STATUS_NONE ? nightRule.statusCode() : STATUS_NIGHT_ALERT;
        }

        int flags = EFF_FLAG_OUTDOOR | EFF_FLAG_IDLE_ACTION;
        if (night) {
            flags |= EFF_FLAG_NOCTURNAL;
        }
        if (slipScale > 0.01) {
            flags |= EFF_FLAG_SLIP;
        }
        if (windScale > 0.01) {
            flags |= EFF_FLAG_WIND;
        }
        if (sky == WeatherProfile.STORM.id()) {
            flags |= EFF_FLAG_LIGHTNING_WARN;
        }

        String summary = buildHudSummary(mapId, sky, night, physMelee, physRanged, expMul, dropMul);
        return new EffectiveBehavior(
                true, night, physMelee, physRanged, windDelta,
                mobSpeed, mobAggro, dmgTaken, expMul, dropMul,
                status, slipScale, windScale, flags, summary
        );
    }

    /** 拼装实时增减伤/经验摘要，供客户端 HUD 直接显示（不再客户端硬编码）。 */
    private static String buildHudSummary(int mapId, int sky, boolean night,
                                          double physMelee, double physRanged,
                                          double expMul, double dropMul) {
        List<String> parts = new ArrayList<>(5);
        // 1. 元素规则摘要（读 WeatherElementManager 权威快照）
        appendElementHint(parts, mapId, Element.LIGHTING, "雷");
        appendElementHint(parts, mapId, Element.ICE, "冰");
        appendElementHint(parts, mapId, Element.FIRE, "火");
        appendElementHint(parts, mapId, Element.HOLY, "圣");
        appendElementHint(parts, mapId, Element.POISON, "毒");
        appendElementHint(parts, mapId, Element.DARKNESS, "暗");

        // 2. 物理/通用摘要
        if (Math.abs(physMelee - 1.0) >= 0.03) {
            parts.add("近战" + fmtPct(physMelee));
        }
        if (Math.abs(physRanged - 1.0) >= 0.03) {
            parts.add("远程" + fmtPct(physRanged));
        }
        if (expMul > 1.02) {
            parts.add((night ? "夜" : "") + "经验" + fmtPct(expMul));
        }
        if (dropMul > 1.02 && parts.size() < 4) {
            parts.add("掉率" + fmtPct(dropMul));
        }
        if (parts.isEmpty()) {
            return night ? "夜色平静" : "";
        }
        // 控制 HUD 单行长度，最多取前 4 项
        if (parts.size() > 4) {
            parts = parts.subList(0, 4);
        }
        return String.join(" ", parts);
    }

    private static void appendElementHint(List<String> parts, int mapId, Element elem, String label) {
        double m = WeatherElementManager.multiplierForMap(mapId, elem, WeatherElementDamage.SCOPE_SKILL);
        if (Math.abs(m - 1.0) >= 0.05) {
            parts.add(label + fmtPct(m));
        }
    }

    /** 2026-12-23 参考图同款：拆出正向伤害加成摘要（绿色 [+] 行）。 */
    public static String buildBuffSummary(int mapId, EffectiveBehavior eff) {
        List<String> pos = new ArrayList<>();
        collectElementSplit(pos, null, mapId);
        if (eff.physMeleeMul() > 1.01) pos.add("近战" + fmtPct(eff.physMeleeMul()));
        if (eff.physRangedMul() > 1.01) pos.add("远程" + fmtPct(eff.physRangedMul()));
        return String.join(", ", pos);
    }

    /** 2026-12-23 参考图同款：拆出负向伤害削弱摘要（红色 [-] 行）。 */
    public static String buildNerfSummary(int mapId, EffectiveBehavior eff) {
        List<String> neg = new ArrayList<>();
        collectElementSplit(null, neg, mapId);
        if (eff.physMeleeMul() < 0.99) neg.add("近战" + fmtPct(eff.physMeleeMul()));
        if (eff.physRangedMul() < 0.99) neg.add("远程" + fmtPct(eff.physRangedMul()));
        return String.join(", ", neg);
    }

    /** 2026-12-23 参考图同款：怪物移速与行为修正摘要。 */
    public static String buildMobModSummary(int sky, boolean night, EffectiveBehavior eff) {
        List<String> parts = new ArrayList<>();
        if (sky == 2 || sky == 5) {
            int pct = (int) Math.round((eff.mobSpeedMul() - 1.0) * 100.0);
            parts.add("非冰怪移速" + (pct >= 0 ? "+" : "") + pct + "%");
        } else if (sky == 1 || sky == 4) {
            parts.add("火怪萎靡/雷水怪活跃");
        } else if (sky == 8) {
            parts.add("视野缩窄/怪物移速" + fmtPct(eff.mobSpeedMul()));
        } else if (Math.abs(eff.mobSpeedMul() - 1.0) >= 0.02) {
            parts.add("怪物移速" + fmtPct(eff.mobSpeedMul()));
        }
        if (night) {
            parts.add("夜行激化 经验" + fmtPct(eff.expMul()));
        }
        return String.join("; ", parts);
    }

    private static void collectElementSplit(List<String> pos, List<String> neg, int mapId) {
        Object[][] elems = {
                { Element.ICE, "冰" }, { Element.LIGHTING, "雷" }, { Element.FIRE, "火" },
                { Element.HOLY, "圣" }, { Element.POISON, "毒" }, { Element.DARKNESS, "暗" }
        };
        for (Object[] pair : elems) {
            double m = WeatherElementManager.multiplierForMap(mapId, (Element) pair[0], WeatherElementDamage.SCOPE_SKILL);
            if (m > 1.01 && pos != null) {
                pos.add(pair[1] + fmtPct(m));
            } else if (m < 0.99 && neg != null) {
                neg.add(pair[1] + fmtPct(m));
            }
        }
    }

    private static String fmtPct(double mul) {
        int pct = (int) Math.round((mul - 1.0) * 100.0);
        return (pct >= 0 ? "+" : "") + pct + "%";
    }

    private static Map<Integer, Rule> buildDefaultRules() {
        Map<Integer, Rule> m = new HashMap<>();
        m.put(0, new Rule(0, 1.05, 1.05, 0.00, 1.00, 1.00, 0.95, 1.00, 1.00, STATUS_SUN_VITAL, 0.00, 0.40));
        m.put(1, new Rule(1, 1.00, 0.95, 0.03, 0.96, 0.95, 1.00, 1.05, 1.05, STATUS_WET, 0.25, 0.70));
        m.put(2, new Rule(2, 1.00, 0.95, 0.04, 0.92, 0.95, 1.00, 1.05, 1.05, STATUS_CHILL, 0.85, 0.80));
        m.put(3, new Rule(3, 1.00, 1.00, 0.02, 1.00, 1.00, 1.00, 1.00, 1.00, STATUS_NONE, 0.00, 0.60));
        m.put(4, new Rule(4, 1.10, 0.90, 0.08, 1.08, 1.12, 1.08, 1.12, 1.10, STATUS_WET, 0.35, 1.25));
        m.put(5, new Rule(5, 1.08, 0.90, 0.08, 0.88, 1.05, 1.05, 1.12, 1.10, STATUS_CHILL, 1.15, 1.25));
        m.put(6, new Rule(6, 1.05, 1.05, 0.03, 1.00, 1.00, 1.00, 1.05, 1.05, STATUS_SUN_VITAL, 0.00, 0.75));
        m.put(7, new Rule(7, 1.05, 1.05, 0.02, 0.98, 0.95, 0.95, 1.08, 1.08, STATUS_SUN_VITAL, 0.00, 0.55));
        m.put(8, new Rule(8, 1.12, 0.88, 0.10, 1.05, 0.90, 1.05, 1.10, 1.10, STATUS_SAND, 0.10, 1.30));
        m.put(9, new Rule(9, 1.05, 1.00, 0.00, 1.12, 1.18, 1.10, 1.15, 1.10, STATUS_NIGHT_ALERT, 1.00, 1.00));
        return Collections.unmodifiableMap(m);
    }

    private static double clamp(BigDecimal v, double min, double max, double def) {
        if (v == null) {
            return def;
        }
        return clampVal(v.doubleValue(), min, max);
    }

    private static double clampVal(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
