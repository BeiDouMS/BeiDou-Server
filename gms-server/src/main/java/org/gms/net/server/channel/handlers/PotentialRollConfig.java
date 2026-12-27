/*
 * PotentialRollConfig — 197 魔方 roll 的两张静态表移植（defaultRate by 道具×品级、defaultPotentialFlag by 道具）。
 *
 * 权威来源（197 6.22 源码）：
 *   - CubeConfig.java:16  CHANCE_DATA {道具ID: {rank1,2,3} 概率%}（逐档 R→E/E→U/U→L）
 *   - ItemConstants.java:3142-3213 getDefaultPotentialFlag(itemid)
 *   - ItemConstants.java:3437-3449 PotentialFlag 位定义
 *
 * [2026-12-07] 用途：本端 EnhanceHandler 逐档 roll 品级时，按 cashId（魔方道具ID）取
 * 概率档与 flag，替代原来"按族 tier-up + max() 一次性跳级"的简化模型。
 * 注意：这是"完整逐档状态机"的输入数据，概率口径按 197 表；展示概率仍走 EnhanceConfig
 * （与本端实际 roll 对齐）——为避免展示/判定再脱节，本 roll 也用 EnhanceConfig 的族表作为
 * defaultRate 基底（197 表按道具更细，此处作为可选覆盖）。
 */
package org.gms.net.server.channel.handlers;

import java.util.HashMap;
import java.util.Map;

public final class PotentialRollConfig {
    private PotentialRollConfig() {}

    // PotentialFlag 位（197 ItemConstants.java:3437-3449）
    public static final int F_B = 1, F_A = 2, F_S = 4, F_SS = 8;
    public static final int F_DOWN = 16;        // 等级下降
    public static final int F_COUNT = 32;       // 调整潜能条数
    public static final int F_UNTRADE = 64;     // 洗后无法交易
    public static final int F_EQUAL = 128;      // 对等
    public static final int F_NO_USELESS = 256; // 去掉无用潜能
    public static final int F_SAME2 = 512;      // 前两条相同
    public static final int F_ADD = 1024;       // 附加潜能
    public static final int F_CASH = 2048;      // 点券光环
    public static final int F_NO_UP = 4096;     // 无法提升潜能等级

    /** 197 getDefaultPotentialFlag(itemid)：默认 B|A|S|SS=15，按道具微调。 */
    public static int defaultPotentialFlag(int itemid) {
        int flag = F_B | F_A | F_S | F_SS;
        switch (itemid) {
            case 2711000: case 2711001: case 2711009: case 2711011:
                flag -= F_S;
                // fall-through 197 原码：接着减 SS
            case 2710001: case 2711002: case 2711003: case 2711005: case 2711007:
            case 2711008: case 2711010: case 2711012: case 2711014: case 2711015:
            case 2711016: case 2711018: case 2711019: case 2711020:
            case 5062000: case 5062102:
                flag -= F_SS; break;
            case 2710000:
                flag = (flag - F_SS) | F_DOWN; break;
            case 3994895:
                flag |= F_UNTRADE; break;
            case 5062001:
                flag = (flag - F_SS) | F_COUNT; break;
            case 5062013:
                flag |= F_NO_USELESS; break;
            case 5062005: case 5062006: case 5062021:
                flag |= F_EQUAL; break;
            case 5062008: case 5062019:
                flag |= F_SAME2; break;
            case 10000: case 5062500: case 5062501: case 5062502: case 5062503:
                flag |= F_ADD; break;
        }
        // 197 的奇异潜能变化魔方属于 273 系列。50625xx 是附加魔方，允许升阶。
        return flag;
    }

    /** 品级上限（197 randNewState:1325）：按 flag 给 state 最大值（本端口径 1..4）。 */
    public static int maxState(int flag) {
        if ((flag & F_SS) != 0) return 4;
        if ((flag & F_S) != 0) return 3;
        if ((flag & F_A) != 0) return 2;
        return 1;
    }
}
