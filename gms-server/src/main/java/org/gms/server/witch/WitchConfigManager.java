package org.gms.server.witch;

import lombok.extern.slf4j.Slf4j;
import org.gms.dao.entity.BreakthroughTierDO;
import org.gms.dao.entity.WitchActivityConfigDO;
import org.gms.dao.entity.WitchRewardDO;
import org.gms.dao.mapper.BreakthroughTierMapper;
import org.gms.dao.mapper.WitchActivityConfigMapper;
import org.gms.dao.mapper.WitchRewardMapper;
import org.gms.manager.ServerManager;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * 魔女森林 / 突破石配置缓存（DB 权威，Web 可配，reload 热更 + 时段轮换）。
 * 照 SetItemManager 的 volatile 不可变快照 + synchronized reload 骨架。
 * 严格 DB 语义：表空/禁用 → 空快照，draw/find 返回 null，handler 不扣券直接回失败包。
 */
@Slf4j
public final class WitchConfigManager {
    /** 奖项（仅当前时段生效且 enabled 的，reload 时过滤）。 */
    private static volatile List<WitchRewardDO> activeRewards = Collections.emptyList();
    /** 档位（仅当前时段生效且 enabled 的）。 */
    private static volatile List<BreakthroughTierDO> activeTiers = Collections.emptyList();
    /** 全局配置单行（null = 无配置，严格语义下活动不可用）。 */
    private static volatile WitchActivityConfigDO activityConfig = null;
    private static volatile boolean loaded = false;

    private WitchConfigManager() { }

    private static WitchRewardMapper rewardMapper() {
        return ServerManager.getApplicationContext().getBean(WitchRewardMapper.class);
    }
    private static BreakthroughTierMapper tierMapper() {
        return ServerManager.getApplicationContext().getBean(BreakthroughTierMapper.class);
    }
    private static WitchActivityConfigMapper configMapper() {
        return ServerManager.getApplicationContext().getBean(WitchActivityConfigMapper.class);
    }

    /** 时段生效判定：from/to 为 NULL=全天；from==to=全天；from>to=跨午夜。 */
    private static boolean inWindow(LocalTime now, LocalTime from, LocalTime to) {
        if (from == null || to == null || from.equals(to)) return true;
        if (from.isBefore(to)) return !now.isBefore(from) && now.isBefore(to);
        // 跨午夜：now>=from 或 now<to
        return !now.isBefore(from) || now.isBefore(to);
    }

    /** 启动/热更/定时轮换：读 3 表 → 按当前时段过滤 → 不可变快照原子替换。 */
    public static synchronized void reload() {
        LocalTime now = LocalTime.now();
        List<WitchRewardDO> rewards = Collections.emptyList();
        List<BreakthroughTierDO> tiers = Collections.emptyList();
        WitchActivityConfigDO cfg = null;
        try {
            // 用 selectAll + Java 端排序，避免依赖 APT 生成的 TableDef 常量。
            List<WitchRewardDO> allRewards = new ArrayList<>(rewardMapper().selectAll());
            allRewards.sort((a, b) -> {
                int sa = a.getSortOrder() == null ? 0 : a.getSortOrder();
                int sb = b.getSortOrder() == null ? 0 : b.getSortOrder();
                return Integer.compare(sa, sb);
            });
            rewards = allRewards.stream()
                    .filter(r -> r.getEnabled() == null || r.getEnabled() == 1)
                    .filter(r -> inWindow(now, r.getEffectiveFrom(), r.getEffectiveTo()))
                    .collect(Collectors.collectingAndThen(Collectors.toList(), Collections::unmodifiableList));

            List<BreakthroughTierDO> allTiers = new ArrayList<>(tierMapper().selectAll());
            allTiers.sort((a, b) -> {
                int sa = a.getSortOrder() == null ? 0 : a.getSortOrder();
                int sb = b.getSortOrder() == null ? 0 : b.getSortOrder();
                return Integer.compare(sa, sb);
            });
            tiers = allTiers.stream()
                    .filter(t -> t.getEnabled() == null || t.getEnabled() == 1)
                    .filter(t -> inWindow(now, t.getEffectiveFrom(), t.getEffectiveTo()))
                    .collect(Collectors.collectingAndThen(Collectors.toList(), Collections::unmodifiableList));

            List<WitchActivityConfigDO> cfgs = configMapper().selectAll();
            for (WitchActivityConfigDO c : cfgs) {
                if (c.getEnabled() != null && c.getEnabled() == 0) continue;
                cfg = c; // 约定单行；多行取第一个
                break;
            }
        } catch (Exception e) {
            log.error("[WitchConfig] reload failed, applying empty snapshot (strict DB semantics)", e);
            // 严格语义：异常也置空，不回退代码默认；但保留 cfg=null 使活动不可用。
            rewards = Collections.emptyList();
            tiers = Collections.emptyList();
            cfg = null;
        }
        activeRewards = rewards;
        activeTiers = tiers;
        activityConfig = cfg;
        loaded = true;
        log.info("[WitchConfig] reloaded: rewards={} tiers={} config={}",
                activeRewards.size(), activeTiers.size(), activityConfig != null ? "present" : "ABSENT");
    }

    public static void ensureLoaded() {
        if (!loaded) reload();
    }

    // ---------- handler 读取 API（严格 DB 语义：无配置返回 null / 0） ----------

    /** 单次消耗点券；无配置返回 -1（handler 据此拒绝，不扣券）。 */
    public static int cost(boolean highPool) {
        WitchActivityConfigDO c = activityConfig;
        if (c == null) return -1;
        Integer v = highPool ? c.getCost100() : c.getCost50();
        return v == null ? -1 : v;
    }

    /** 十连次数；无配置返回 0。 */
    public static int tenDrawCount() {
        WitchActivityConfigDO c = activityConfig;
        return (c == null || c.getTenDrawCount() == null) ? 0 : c.getTenDrawCount();
    }

    /** 当前时段生效的奖项条目；无数据返回 null（handler 回"暂无奖励"且不扣券）。 */
    public static WitchRewardDO draw(boolean highPool) {
        int pool = highPool ? 1 : 0;
        List<WitchRewardDO> poolRewards = new ArrayList<>();
        for (WitchRewardDO r : activeRewards)
            if (r.getPoolType() != null && r.getPoolType() == pool) poolRewards.add(r);
        if (poolRewards.isEmpty()) return null;
        int total = 0;
        for (WitchRewardDO r : poolRewards) total += (r.getWeight() == null ? 0 : r.getWeight());
        if (total <= 0) return null;
        int roll = ThreadLocalRandom.current().nextInt(total);
        for (WitchRewardDO r : poolRewards) {
            roll -= (r.getWeight() == null ? 0 : r.getWeight());
            if (roll < 0) return r;
        }
        return poolRewards.get(poolRewards.size() - 1);
    }

    /** 按 itemId 找档位；itemId=0 表示选第一个持有的档位（由 handler 传 countProvider）。 */
    public static BreakthroughTierDO find(int itemId, java.util.function.IntPredicate countProvider) {
        if (itemId != 0) {
            for (BreakthroughTierDO t : activeTiers)
                if (t.getItemId() != null && t.getItemId() == itemId) return t;
            return null;
        }
        for (BreakthroughTierDO t : activeTiers)
            if (t.getItemId() != null && countProvider.test(t.getItemId())) return t;
        return null;
    }

    /** 当前所有生效档位（用于 OPEN 统计持有数）。 */
    public static List<BreakthroughTierDO> tiers() {
        return activeTiers;
    }

    /** 奇迹时间：当前时刻落在配置窗口内返回 1。 */
    public static int miracleNow() {
        WitchActivityConfigDO c = activityConfig;
        if (c == null) return 0;
        return inWindow(LocalTime.now(), c.getMiracleFrom(), c.getMiracleTo()) ? 1 : 0;
    }

    /** 活动剩余秒数（距 end_at），未设置返回 0，过期返回 -1。 */
    public static int secondsUntilEnd() {
        WitchActivityConfigDO c = activityConfig;
        if (c == null || c.getEndAt() == null) return 0;
        long remain = c.getEndAt().getTime() - System.currentTimeMillis();
        return remainingSeconds(remain);
    }

    static int remainingSeconds(long remain) {
        return remain <= 0 ? -1 : (int) Math.min(Integer.MAX_VALUE, 1L + (remain - 1L) / 1000L);
    }

    /** 活动是否已结束（严格语义：到期不可抽）。 */
    public static boolean isExpired() {
        WitchActivityConfigDO c = activityConfig;
        return c != null && c.getEndAt() != null && c.getEndAt().getTime() <= System.currentTimeMillis();
    }

    /**
     * 奖池预览：每个评级(0..4)取权重最高的一条作为代表道具，普通池+高级池各 5 条。
     * 返回 {poolType,itemId,grade} 扁平三元组列表，供待抽奖格子显示「可获得奖励」。
     */
    public static Preview preview() {
        java.util.List<Integer> ids = new ArrayList<>();
        java.util.List<Integer> grades = new ArrayList<>();
        int normal = 0;
        for (int pool = 0; pool <= 1; pool++) {
            final int p = pool;
            for (int g = 0; g <= 4; g++) {
                final int grade = g;
                WitchRewardDO best = null;
                for (WitchRewardDO r : activeRewards) {
                    if (r.getPoolType() == null || r.getPoolType() != p) continue;
                    if (r.getGrade() == null || r.getGrade() != grade) continue;
                    if (r.getItemId() == null) continue;
                    if (best == null || (r.getWeight() != null && best.getWeight() != null
                            && r.getWeight() > best.getWeight())) best = r;
                }
                if (best != null) { ids.add(best.getItemId()); grades.add(grade); }
            }
            if (pool == 0) normal = ids.size();
        }
        return new Preview(ids, grades, normal);
    }

    public static final class Preview {
        public final java.util.List<Integer> itemIds;
        public final java.util.List<Integer> grades;
        public final int normalCount;
        Preview(java.util.List<Integer> ids, java.util.List<Integer> gs, int normal) {
            itemIds = ids;
            grades = gs;
            normalCount = normal;
        }
    }

    /** 定时轮换周期（毫秒）；无配置给 5 分钟兜底。 */
    public static long rotationIntervalMillis() {
        WitchActivityConfigDO c = activityConfig;
        int cycleMin = (c == null || c.getCycleMinutes() == null) ? 5 : c.getCycleMinutes();
        if (cycleMin < 1) cycleMin = 5;
        return cycleMin * 60_000L;
    }

    public static boolean hasConfig() {
        return activityConfig != null;
    }

    /** 当前时段生效奖项数（供 Web reload 状态反馈）。 */
    public static int activeRewardCount() {
        return activeRewards.size();
    }

    /** 当前时段生效档位数（供 Web reload 状态反馈）。 */
    public static int activeTierCount() {
        return activeTiers.size();
    }
}
