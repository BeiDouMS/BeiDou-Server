/*
 * PotentialCubeConfig — 高版本魔方道具白名单、升阶概率与品级规则（BWiki 口径）。
 *
 * 统一品级口径：potState / addState 均为 1=B(Rare), 2=A(Epic), 3=S(Unique), 4=SS(Legendary)；
 * 兼容读取旧库 17..20 自动归一化为 1..4。所有概率/道具 id 集中在本类，便于单点维护。
 */
package org.gms.net.server.channel.handlers;

import java.util.Map;
import java.util.Set;

/**
 * 魔方升阶概率与道具白名单配置。
 */
public final class PotentialCubeConfig {

    private PotentialCubeConfig() {
    }

    /** 魔方档位：red / black / additional / white / miracle / special。 */
    public static final String RED = "red";
    public static final String BLACK = "black";
    public static final String ADDITIONAL = "additional";
    public static final String WHITE = "white";
    public static final String MIRACLE = "miracle";
    public static final String SPECIAL = "special";

    /** 红魔方升阶率（千分比）：B→A / A→S / S→SS。 */
    public static final int[] RED_UP = {60, 18, 3};
    /** 黑魔方升阶率（千分比）。 */
    public static final int[] BLACK_UP = {150, 35, 14};
    /** 附加魔方升阶率（千分比）。 */
    public static final int[] ADDITIONAL_UP = {48, 20, 5};
    /** 白附加魔方升阶率（千分比）。 */
    public static final int[] WHITE_UP = {100, 40, 10};
    /** 神奇魔方升阶率（千分比）。 */
    public static final int[] MIRACLE_UP = {100, 100, 30};
    /** 特殊/白金魔方升阶率（千分比）。 */
    public static final int[] SPECIAL_UP = {200, 60, 10};

    /** 主潜能魔方道具 ID → 档位（BWiki 高版本 + 既有 197 道具 id 段，严格白名单）。 */
    public static final Map<Integer, String> MAIN_CUBES = Map.ofEntries(
            Map.entry(5062000, RED),     // 红色魔方
            Map.entry(5062002, RED),
            Map.entry(5062003, RED),
            Map.entry(5062006, RED),
            Map.entry(5062009, RED),
            Map.entry(5062010, RED),
            Map.entry(5062011, RED),
            Map.entry(5062014, RED),
            Map.entry(5062015, RED),
            Map.entry(5062016, RED),
            Map.entry(5062017, RED),
            Map.entry(5062022, RED),
            Map.entry(5062023, RED),
            Map.entry(5062024, RED),
            Map.entry(5062100, RED),
            Map.entry(5062001, BLACK),   // 黑色魔方
            Map.entry(5062013, BLACK),
            Map.entry(5062025, BLACK),
            Map.entry(5062026, BLACK),
            Map.entry(5062101, BLACK),
            Map.entry(5062102, BLACK),
            Map.entry(5062104, BLACK),
            Map.entry(5062105, BLACK),
            Map.entry(5062108, BLACK),
            Map.entry(5062109, BLACK),
            Map.entry(5062110, BLACK),
            Map.entry(5062500, MIRACLE), // 神奇魔方
            Map.entry(5062501, MIRACLE),
            Map.entry(5062502, MIRACLE),
            Map.entry(5062503, MIRACLE),
            Map.entry(5062504, MIRACLE)
    );

    /** 附加潜能魔方道具 ID → 档位。 */
    public static final Map<Integer, String> ADDITIONAL_CUBES = Map.ofEntries(
            Map.entry(5062005, ADDITIONAL), // 附加潜能魔方
            Map.entry(5062008, ADDITIONAL),
            Map.entry(5062012, ADDITIONAL),
            Map.entry(5062018, ADDITIONAL),
            Map.entry(5062019, ADDITIONAL),
            Map.entry(5062020, ADDITIONAL),
            Map.entry(5062021, ADDITIONAL),
            Map.entry(5062103, WHITE),      // 白色附加潜能魔方
            Map.entry(5062106, WHITE),
            Map.entry(5062107, WHITE),
            Map.entry(5062111, WHITE),
            Map.entry(5062112, WHITE),
            Map.entry(10000, ADDITIONAL)    // 197 默认附加标志兼容
    );

    /** 潜能印章 / 附加印章道具白名单。 */
    public static final Set<Integer> POTENTIAL_STAMPS = Set.of(5061001, 5061002, 5061003, 5061004);
    public static final Set<Integer> ADDITIONAL_STAMPS = Set.of(5061101, 5061102, 5061103);

    /** 归一化旧库品级：1..4 原样，17..20 → 1..4，其它 → 1。 */
    public static int normalizeState(int state) {
        if (state >= 17 && state <= 20) {
            return state - 16;
        }
        return (state >= 1 && state <= 4) ? state : 1;
    }

    /** 取指定魔方档位对应品级升阶率（下标 = 当前品级-1，1..3 对应 B→A/A→S/S→SS）。 */
    public static int[] upRates(String tier) {
        return switch (tier) {
            case BLACK -> BLACK_UP;
            case ADDITIONAL -> ADDITIONAL_UP;
            case WHITE -> WHITE_UP;
            case MIRACLE -> MIRACLE_UP;
            case SPECIAL -> SPECIAL_UP;
            default -> RED_UP;
        };
    }
}
