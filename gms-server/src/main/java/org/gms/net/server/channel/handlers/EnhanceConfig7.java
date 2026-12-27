/*
 * EnhanceConfig7 — 强化族 14..20（占位族真实逻辑）配置中心。
 *
 * 契约依据：
 *   docs/features/ui004-enhancement-ui-port-2026-11/CONTRACT-7.md
 *   docs/features/ui004-enhancement-ui-port-2026-11/CONTRACT.md
 *
 * 重要声明（CONTRACT-7 §依据 / §诚实边界）：
 *   下列道具 id / 概率 / 奖池 / 权重 / 阈值全部是【社区资料 / 跨版本初值，非 CMS192 官方】。
 *   192 客户端二进制加壳（ida-192.md），原生概率与道具数值不可静态取证；本表是公开机制 +
 *   本端数据结构的重建，作为可单点修改的自造协议配置（用户 D3=A 接受）。所有数值集中在此，
 *   禁止散落到 EnhanceHandler 硬编码；上线前如需贴合真实运营版本，只改本文件一处即可。
 *
 * 诚实边界（s9 无对应字段/数据，实现里显式预留，勿臆造）：
 *   - 药剂罐容量 / 自动填充 / 时效：s9 玩家无 potionPot 容量字段；
 *   - 铁砧外观同步：s9 Equip 无 skin/外观字段；
 *   - Soul option 数值表：s9 无数据，仅用本表 id 列表做权重随机。
 */
package org.gms.net.server.channel.handlers;

import java.util.HashMap;
import java.util.Map;

/**
 * 强化族 14..20 配置（静态常量，可单点改）。
 *
 * <p>全部为社区/跨版本初值，非 CMS192 官方数值；参见 CONTRACT-7 诚实边界。</p>
 */
public final class EnhanceConfig7 {

    private EnhanceConfig7() {
        // 纯配置类，禁止实例化。
    }

    // =========================================================================
    // 族 14 — 石净化 stonePurify（5060023 混沌净化石 + 混沌箱 → 随机 1 件）
    // =========================================================================

    public static final int PURIFY_STONE_ID = 5060023;
    public static final int PURIFY_BOX_ID = 4170041;

    // 192 / 282 未公布混沌箱权重。仅投放 XY083 已有的卷轴，按相对权重抽一件。
    public static final int[][] PURIFY_REWARDS = {
            {2040804, 45}, {2043001, 30}, {2049100, 20}, {2340000, 5}
    };
    public static final int[] PURIFY_RARE_IDS = {2049100, 2340000};

    // =========================================================================
    // 族 15 — 宝石炼金 jewelCraft（两枚同级宝石 → 按概率产高一级 / 失败返 1 原级）
    // =========================================================================

    /**
     * 宝石等级链（索引 = 当前级别，值 = itemId；0=C, 1=B, 2=A, 3=S）。
     * 社区/跨版本初值，非 CMS192 官方；S 级为上限不可再合成。
     */
    public static final int[] JEWEL_IDS = {
            5062400, // C 级宝石（占位号段，非 CMS192 官方）
            5062401, // B 级
            5062402, // A 级
            5062403, // S 级（顶级，合成上限）
    };

    /** 宝石 id → 等级 的反查表（由 JEWEL_IDS 生成，禁止另写死）。 */
    public static final Map<Integer, Integer> JEWEL_LEVEL;

    /** 各等级→高一级的合成成功率（索引 = 当前级别：C→B 70% / B→A 50% / A→S 30%）。社区整理值，非 CMS192 官方。 */
    public static final double[] JEWEL_RATE = {0.70, 0.50, 0.30};

    /** 宝石合成总开关（UI 存在故默认 true；CMS192 是否实装未确证）。社区/跨版本初值，非 CMS192 官方。 */
    public static final boolean JEWEL_ENABLED = true;

    static {
        Map<Integer, Integer> m = new HashMap<>();
        for (int i = 0; i < JEWEL_IDS.length; i++) {
            m.put(JEWEL_IDS[i], i);
        }
        JEWEL_LEVEL = java.util.Collections.unmodifiableMap(m);
    }

    // =========================================================================
    // 族 16 — 协同机 SynergyMachine（2048400/2048401/2048402/2048406 两件→一件）
    // =========================================================================

    /**
     * 协同机配方（机器 itemId → 产物池 itemId[]，100% 成功、池内随机）。
     * 社区/跨版本初值，非 CMS192 官方；两件输入为 cashId + matSlot 两个消耗品。
     */
    public static final Map<Integer, int[]> SYNERGY_RECIPES;

    /** 2048402 宝石合成机 itemId（CMS192 标注“现在无法使用”）。社区/跨版本初值，非 CMS192 官方。 */
    public static final int SYNERGY_2048402_ID = 2048402;

    /** 2048402 宝石合成机在 CMS192 标注“现在无法使用”→ 默认关闭（返回 fail 且不消耗）。社区/跨版本初值。 */
    public static final boolean SYNERGY_2048402_ENABLED = false;

    /** 配方允许作为“输入机器”的 id 集合（由 SYNERGY_RECIPES 派生，禁止另写死）。 */
    public static final int[] SYNERGY_INPUT_IDS = {2048400, 2048401, 2048402, 2048406};

    /** 产物类不可再作为输入合成（CONTRACT-7 §族 16 排除产物类）。社区/跨版本初值，非 CMS192 官方。 */
    public static final int[] SYNERGY_RESULT_IDS = {2048500, 2048501, 2048502, 2048506};

    static {
        Map<Integer, int[]> r = new HashMap<>();
        // 社区/跨版本初值（公开协同机机制 + 本端号段），非 CMS192 官方掉落表。
        r.put(2048400, new int[]{2048500, 2048501}); // 协同机 1
        r.put(2048401, new int[]{2048501, 2048502}); // 协同机 2
        r.put(2048402, new int[]{2048502, 2048506}); // 宝石合成机（默认关闭）
        r.put(2048406, new int[]{2048506, 2048500}); // 协同机 3
        SYNERGY_RECIPES = java.util.Collections.unmodifiableMap(r);
    }

    // =========================================================================
    // 族 17 — 卷轴协同 ScrollSynergyMachine（2 张 204 前缀卷轴 → 1 本神秘卷轴书，untradeable）
    // =========================================================================

    /** 卷轴协同输入前缀判定：itemId / 100 == 204（USE 页 204xxx 卷轴）。社区/跨版本初值，非 CMS192 官方。 */
    public static final int SCROLL_SYNERGY_PREFIX = 204;

    /** 神秘卷轴书奖池（2 张 204 卷轴 → 1 本，100%，池内随机）。社区/跨版本初值，非 CMS192 官方。 */
    public static final int[] SCROLL_SYNERGY_RESULT = {
            2043000, // 神秘卷轴书 A（示例号段，非 CMS192 官方）
            2043001, // 神秘卷轴书 B
            2043002, // 神秘卷轴书 C
    };

    /** 卷轴协同产物不可交易标记（沿用 ItemConstants.UNTRADEABLE=0x08）。CONTRACT-7 §族 17：untradeable。 */
    public static final short SCROLL_SYNERGY_FLAG = 0x08;

    // =========================================================================
    // 族 18 — 物品罐 itemPot（200xxxx HP/MP 药水 → 按系数回血回蓝，消耗 1）
    // =========================================================================

    /** 物品罐恢复系数：药水基础 HP/MP 值 × 1.2 直接恢复角色。社区/跨版本初值，非 CMS192 官方。 */
    public static final double POT_HEAL_FACTOR = 1.2;

    /** HP/MP 药水号段判定：itemId / 10000 == 200（USE 页 200xxxx）。社区/跨版本初值，非 CMS192 官方。 */
    public static final int POTION_PREFIX = 200;

    // =========================================================================
    // 族 19 — 大师作品/神奇铁砧 MasterPiece（5062400 + 功能件 + 外形件）
    // =========================================================================

    /** 神奇铁砧 itemId（cashId，CONTRACT.md 族 19；客户端 UIItemInventory.cpp:882 同值）。社区/跨版本初值，非 CMS192 官方。 */
    public static final int MASTERPIECE_ANVIL_ID = 5062400;

    /**
     * 铁砧允许的部位类别（itemId / 10000 前缀，12 类；CAP/CAPE/COAT/LONGCOAT/PANTS/SHOES/
     * GLOVES/SHIELD/RING + 武器 13x/14x 合并为 130/140）。社区/跨版本初值，非 CMS192 官方。
     * 同部位白名单 + 同性别或通用校验；两件 Equip 必须来自不同槽位。
     */
    public static final int[] MASTERPIECE_ALLOWED_PARTS = {
            100, 110, 104, 105, 106, 107, 108, 109, 111, 130, 140, 180,
    };

    // =========================================================================
    // 族 20 — 灵魂收集 SoulCollector（碎片 ≥10 → 魂；武器 + 魂 → 装魂 +20 攻魔）
    // =========================================================================

    /** Boss 灵魂碎片 itemId 列表（同种 ≥SOUL_SHARD_TO_SOUL 枚可换 1 个魂）。社区/跨版本初值，非 CMS192 官方。 */
    public static final int[] SOUL_SHARD_IDS = {
            5062001, // 示例：碎片 id 段（非 CMS192 官方）
            5062002,
            5062003,
    };

    /** 魂（可装配到武器的宝珠）itemId 列表；与 SoulWeaponService.LEGACY_ORB_IDS 保持一致。 */
    // [2026-12-15] 5062103 让位给 192 一手 Cash.u8.txt:238「梦幻的神奇魔方」(9 周年魔方)，
    // 原魂占位 id 换为同段未占用 5062113；客户端 soul_cash 同步移除 5062103。
    // [2026-12-23 第三批] 5062102 与黑魔方（PotentialCubeConfig.BLACK）ID 冲突，从魂池移除。
    public static final int[] SOUL_RESULT_IDS = {
            5062101, // 普通魂 30 天（示例 id，非 CMS192 官方）
            5062113, // 原 5062103（魔方 id 冲突，2026-12-15 改）
    };

    /** 碎片兑换魂所需同种数量。CONTRACT-7 §族 20：10；社区/跨版本初值，非 CMS192 官方。 */
    public static final int SOUL_SHARD_TO_SOUL = 10;

    /** 装魂后装备攻击/魔攻加成（watk/matk 各 +N，覆盖旧魂时先减旧加成再加 N）。CONTRACT-7 §族 20：20。社区/跨版本初值。 */
    public static final int SOUL_EQUIP_ATK = 20;
}
