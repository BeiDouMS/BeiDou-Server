/*
 * DailyGiftStore — 192 原生 28 天每日礼物的 per-character 状态存储（slot2 独立表）。
 *
 * 设计（与 DailyCheckinStore 同范式，但不复用其文件/表）：
 * - 状态只落在独立表 `daily_gift_state`（见 resources/db/extensions/V1.11.68__daily_gift_state.sql，
 *   由运维手动执行 DDL），绝不修改 characters 表或 Character 存档结构。
 * - 表缺失 / SQL 异常时自动降级为纯内存状态（tableUsable 关闭），不抛异常、不阻塞角色加载；
 *   运维建表后重启即开始持久化。
 * - 月限：giftMonthKey(YYYYMM) 变化时重置 premiumLeft（月内 premium 次数），与 192
 *   DAILYGIFTDATA.nPremiumCount 语义对齐（协议证据 §2.2/§4.2）；本端快照固定 premiumLeft=1。
 * - 周期：24h 内只能领一次（giftLastClaim 门）；距上次领奖超过 48h 或已领满 28 天
 *   则重置整个 28 天周期（day=0, claimedMask=0），与签到 Store 的 LAPSE 语义一致。
 *
 * 语言：中文注释（与现有风格一致）；日志：INFO/WARN 上线级节点，无 DBG 残留。
 */
package org.gms.server;

import org.gms.dao.JdbcStatements;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.util.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class DailyGiftStore {
    private static final Logger log = LoggerFactory.getLogger(DailyGiftStore.class);

    public static final int CYCLE_DAYS = 28;
    private static final long PERIOD_MS = 86_400_000L;   // 24 小时领奖门
    private static final long LAPSE_MS = 2L * PERIOD_MS; // 超过 48 小时未领 → 重置 28 天周期
    private static final short DEFAULT_PREMIUM_LEFT = 1; // 192 协议快照固定 premiumLeft=1

    /** 单角色状态：加载后常驻内存，领奖时 applyClaim 并回写独立表。 */
    public static final class State {
        public int day = 0;                 // 最后领取日（0..28；0=本周期未领）
        public int claimedMask = 0;         // 28 位已领掩码（bit0=第1天）
        public long lastClaimMs = 0;        // 上次领奖时刻（epoch millis，24h 门）
        public int monthKey = 0;            // 上次领奖月份 YYYYMM（跨月重置 premium）
        public short premiumLeft = DEFAULT_PREMIUM_LEFT; // 本月剩余 premium 次数

        /** 归一到“当前”：返回本周期可领日(1..28)，0 表示 24h 冷却中。顺带处理跨月/周期过期。 */
        public int claimableNow() {
            normalizeMonth();
            if (lastClaimMs <= 0) { day = 0; claimedMask = 0; return 1; }
            long elapsed = System.currentTimeMillis() - lastClaimMs;
            if (elapsed < PERIOD_MS) return 0;                       // 24h 冷却，不可领
            if (elapsed >= LAPSE_MS || day >= CYCLE_DAYS) {          // 断档 >48h 或 28 天已满 → 新周期
                day = 0; claimedMask = 0;
                return 1;
            }
            return day + 1;
        }

        /** 领取第 d 天成功后调用：推进天数、置位掩码、刷新 24h 门与月份。 */
        public void applyClaim(int d) {
            normalizeMonth();
            day = d;
            claimedMask |= (1 << (d - 1));
            lastClaimMs = System.currentTimeMillis();
            premiumLeft = (short) Math.max(0, premiumLeft - 1);
        }

        /** 距下次可领的剩余秒数（供 GM 命令提示用）。 */
        public long cooldownSeconds() {
            if (lastClaimMs <= 0) return 0;
            long remain = (lastClaimMs + PERIOD_MS) - System.currentTimeMillis();
            return remain > 0 ? (remain + 999) / 1000 : 0;
        }

        /** 跨月（YYYYMM 变化）时重置 premium 剩余次数；首次加载(monthKey=0)也初始化为 1。 */
        private void normalizeMonth() {
            int now = currentMonthKey();
            if (monthKey != now) {
                monthKey = now;
                premiumLeft = DEFAULT_PREMIUM_LEFT;
            }
        }
    }

    private static final DailyGiftStore INSTANCE = new DailyGiftStore();
    private final Map<Integer, State> memory = new ConcurrentHashMap<>();
    private volatile boolean tableUsable = true; // 惰性探测；首次 SQL 失败后关闭，全内存运行

    public static DailyGiftStore get() { return INSTANCE; }

    private DailyGiftStore() {}

    /** YYYYMM，与 192 monthKey 语义对齐（按服务器本地时区，Asia/Shanghai 由部署环境保证）。 */
    private static int currentMonthKey() {
        LocalDate now = LocalDate.now();
        return now.getYear() * 100 + now.getMonthValue();
    }

    public State get(int charId) {
        State s = memory.get(charId);
        if (s != null) return s;
        s = load(charId);
        State prev = memory.putIfAbsent(charId, s);
        return prev != null ? prev : s;
    }

    /** 尽力持久化一次领奖；缺表/异常不向上抛，只 WARN 一次后转纯内存。 */
    public void save(int charId, State s) {
        if (!tableUsable) return;
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(
                     JdbcStatements.sql(DailyGiftStore.class, "saveInsertDailyGiftState"))) {
            ps.setInt(1, charId);
            ps.setInt(2, s.day);
            ps.setInt(3, s.claimedMask);
            ps.setLong(4, s.lastClaimMs);
            ps.setInt(5, s.monthKey);
            ps.setShort(6, s.premiumLeft);
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warn("[DailyGift] 独立表 daily_gift_state 写入失败，降级为纯内存状态（charId={}）", charId, e);
            tableUsable = false;
        }
    }

    /** 从独立表加载状态；缺表/异常时返回全新状态并降级。 */
    private State load(int charId) {
        State s = new State();
        if (!tableUsable) return s;
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(
                     JdbcStatements.sql(DailyGiftStore.class, "loadSelectDailyGiftState"))) {
            ps.setInt(1, charId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    s.day = rs.getInt("giftDay");
                    s.claimedMask = rs.getInt("giftClaimed");
                    s.lastClaimMs = rs.getLong("giftLastClaim");
                    s.monthKey = rs.getInt("giftMonthKey");
                    s.premiumLeft = rs.getShort("premiumLeft");
                }
            }
            s.normalizeMonth(); // 读取后立刻处理跨月，保证 premiumLeft 与当前月份一致
        } catch (SQLException e) {
            log.warn("[DailyGift] 独立表 daily_gift_state 读取失败，降级为纯内存状态（charId={}）", charId, e);
            tableUsable = false;
        }
        return s;
    }
}
