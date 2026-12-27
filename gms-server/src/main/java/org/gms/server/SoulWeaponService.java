/*
 * 灵魂武器（Soul Weapon）高版本全链路服务 —— 2026-12-23 高版本装备强化重构第三批。
 *
 * 数据来源：高版本灵魂宝珠词条池（攻% / 魔攻% / Boss伤 / 无视 / 暴击率 / 全属性% /
 * 物攻 / 魔攻）与对应灵魂技能映射，词条 id 1..N 落 Equip.soulOption，
 * 技能 id 落 Equip.soulSkill；持久化见 V1.11.84__soul_weapon_columns.sql。
 *
 * 道具 id 段：
 *   - 灵魂卷轴 2590000..2590018（仅武器可用，置 soulEnchanter=scrollId）；
 *   - 灵魂宝珠 2591000..2591999，兼容旧 5062101 / 5062113；
 *     5062102 已从魂池移除——它与黑魔方 (PotentialCubeConfig.BLACK / 5062102) 冲突。
 *
 * 充能：角色内存态 soulCharge 0..1000，打怪充能，满 1000 时最多提供 +20 攻魔，
 * 释放灵魂技能扣 250 充能（旧版兼容接口，不从攻击解包扣费）。
 */
package org.gms.server;

import org.gms.client.Character;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.constants.inventory.ItemConstants;
import org.gms.server.life.Monster;

import java.util.List;
import java.util.Random;

/**
 * 灵魂武器静态服务（无 Spring 依赖，纯公式/内存态，便于离线单测）。
 */
public final class SoulWeaponService {

    /** 灵魂充能上限（角色内存态 0..1000）。 */
    public static final int SOUL_CHARGE_MAX = 1000;
    /** 释放一次灵魂技能扣除的充能。 */
    public static final int SOUL_SKILL_COST = 250;
    /** 满充能提供的固定攻击/魔攻加成上限。 */
    public static final int SOUL_CHARGE_MAX_ATK = 20;
    /** 单只怪物击杀的基础充能。 */
    public static final int CHARGE_PER_MOB = 10;
    /** Boss 怪物额外充能系数（基础充能 ×2）。 */
    public static final int BOSS_CHARGE_MULTIPLIER = 2;

    /** 灵魂卷轴 id 段下界（含）。 */
    public static final int SCROLL_ID_MIN = 2590000;
    /** 灵魂卷轴 id 段上界（含）。 */
    public static final int SCROLL_ID_MAX = 2590018;
    /** 灵魂宝珠 id 段下界（含）。 */
    public static final int ORB_ID_MIN = 2591000;
    /** 灵魂宝珠 id 段上界（含）。 */
    public static final int ORB_ID_MAX = 2591999;
    /** 旧版魂道具兼容 id（5062102 为黑魔方冲突项，明确排除）。 */
    public static final List<Integer> LEGACY_ORB_IDS = List.of(5062101, 5062113);
    /** 与黑魔方冲突、已从灵魂宝珠池移除的 id。 */
    public static final int CONFLICT_BLACK_CUBE_ID = 5062102;

    /** 词条结果码：成功。 */
    public static final int RESULT_OK = 0;
    /** 词条结果码：非武器。 */
    public static final int RESULT_NOT_WEAPON = 1;
    /** 词条结果码：灵魂槽未解锁。 */
    public static final int RESULT_NOT_UNLOCKED = 2;
    /** 词条结果码：道具不是灵魂卷轴/宝珠。 */
    public static final int RESULT_INVALID_ITEM = 3;

    /** 高版本灵魂宝珠词条池（1..N → 词条数值与对应灵魂技能）。 */
    public static final List<SoulOption> SOUL_OPTIONS = List.of(
            new SoulOption(1, "attackPercent", 3, 100),
            new SoulOption(2, "magicAttackPercent", 3, 101),
            new SoulOption(3, "bossDamage", 10, 102),
            new SoulOption(4, "ignorePdr", 5, 103),
            new SoulOption(5, "critRate", 5, 104),
            new SoulOption(6, "allStatPercent", 2, 105),
            new SoulOption(7, "watk", 5, 106),
            new SoulOption(8, "matk", 5, 107)
    );

    private static final Random RANDOM = new Random();

    private SoulWeaponService() {
    }

    /** 单条灵魂宝珠词条：id、key、数值、对应灵魂技能 id。 */
    public record SoulOption(int id, String key, int value, int skillId) {
    }

    /** 灵魂卷轴判定（2590000..2590018）。 */
    public static boolean isSoulScroll(int itemId) {
        return itemId >= SCROLL_ID_MIN && itemId <= SCROLL_ID_MAX;
    }

    /**
     * 灵魂宝珠判定（2591000..2591999 + 旧 5062101/5062113）。
     * 5062102 与黑魔方 ID 冲突，明确返回 false。
     */
    public static boolean isSoulOrb(int itemId) {
        return (itemId >= ORB_ID_MIN && itemId <= ORB_ID_MAX) || LEGACY_ORB_IDS.contains(itemId);
    }

    /** 灵魂卷轴：仅武器可用，置 equip.soulEnchanter=scrollId。 */
    public static int applyScroll(Equip equip, int scrollId) {
        if (!isSoulScroll(scrollId)) {
            return RESULT_INVALID_ITEM;
        }
        if (equip == null || !ItemConstants.isWeapon(equip.getItemId())) {
            return RESULT_NOT_WEAPON;
        }
        equip.setSoulEnchanter(scrollId);
        return RESULT_OK;
    }

    /**
     * 灵魂宝珠：需武器且已解锁灵魂槽，随机抽取词条写 soulOption / soulSkill / soul。
     * soul 字段存宝珠道具 id（兼容客户端单 short 表示），词条与技能另存独立列。
     */
    public static int applyOrb(Equip equip, int orbId, Random random) {
        if (!isSoulOrb(orbId)) {
            return RESULT_INVALID_ITEM;
        }
        if (equip == null || !ItemConstants.isWeapon(equip.getItemId())) {
            return RESULT_NOT_WEAPON;
        }
        if (equip.getSoulEnchanter() <= 0) {
            return RESULT_NOT_UNLOCKED;
        }
        SoulOption option = SOUL_OPTIONS.get((random == null ? RANDOM : random).nextInt(SOUL_OPTIONS.size()));
        equip.setSoulOption(option.id());
        equip.setSoulSkill(option.skillId());
        equip.setSoul(orbId);
        return RESULT_OK;
    }

    /** 按词条 id 取词条（找不到返回 null）。 */
    public static SoulOption getOption(int optionId) {
        if (optionId < 1 || optionId > SOUL_OPTIONS.size()) {
            return null;
        }
        return SOUL_OPTIONS.get(optionId - 1);
    }

    /** 按灵魂技能 id 反查所属词条（找不到返回 null）。 */
    public static SoulOption getOptionBySkill(int skillId) {
        for (SoulOption option : SOUL_OPTIONS) {
            if (option.skillId() == skillId) {
                return option;
            }
        }
        return null;
    }

    /** 角色当前灵魂充能（0..1000）。 */
    public static int getSoulCharge(Character chr) {
        return chr == null ? 0 : chr.getSoulCharge();
    }

    /** 设置角色灵魂充能（clamp 到 0..1000）。 */
    public static void setSoulCharge(Character chr, int charge) {
        if (chr != null) {
            chr.setSoulCharge(Math.max(0, Math.min(SOUL_CHARGE_MAX, charge)));
        }
    }

    /**
     * 打怪充能：每只怪 +10，Boss ×2，上限 1000。
     * 由 Monster.giveExpToCharacter 在击杀经验结算处调用。
     */
    public static void chargeOnMobKill(Character chr, Monster mob) {
        if (chr == null || mob == null || !chr.isAlive() || chr.isChangingMaps()) return;
        var inventory = chr.getInventory(InventoryType.EQUIPPED);
        int delta = CHARGE_PER_MOB * (mob.getStats().isBoss() ? BOSS_CHARGE_MULTIPLIER : 1);
        var item = inventory.getItem((short) -11);
        if (!(item instanceof Equip eq) || !SoulRules.usable(eq, System.currentTimeMillis())) return;
        boolean refresh;
        inventory.lockInventory();
        try {
            if (inventory.getItem((short) -11) != eq || !SoulRules.equippedSocket(eq, System.currentTimeMillis())) return;
            int old = chr.getSoulCharge();
            if (old >= SOUL_CHARGE_MAX) return;
            chr.gainSoulCharge(delta);
            refresh = chargeAttackBonus(old) != chargeAttackBonus(chr.getSoulCharge());
        } finally {
            inventory.unlockInventory();
        }
        if (refresh) chr.reapplyLocalStats();
    }

    /** 满 1000 充能时提供的固定攻魔加成（20 × charge / 1000，最大 +20）。 */
    public static int chargeAttackBonus(int charge) {
        int clamped = Math.max(0, Math.min(SOUL_CHARGE_MAX, charge));
        return SOUL_CHARGE_MAX_ATK * clamped / SOUL_CHARGE_MAX;
    }

    /**
     * 释放灵魂技能：需已装备带 soulSkill 的武器且充能 ≥250，扣 250 充能并返回技能 id；
     * 失败返回 0，不扣充能。
     */
    public static int castSoulSkill(Character chr) {
        return castSoulSkill(chr, 0);
    }

    /**
     * 按实际释放的技能 id 扣充能：仅当该技能等于已装备武器的 soulSkill（或 skillId=0 任意查询）
     * 且充能 ≥250 时扣 250 并返回技能 id；其余情况返回 0 不扣充能。
     */
    public static int castSoulSkill(Character chr, int skillId) {
        if (chr == null || chr.getSoulCharge() < SOUL_SKILL_COST) {
            return 0;
        }
        Item main = chr.getInventory(InventoryType.EQUIPPED).getItem((short)-11);
        if (!(main instanceof Equip eq) || !SoulRules.legacy(eq)
                || !SoulRules.equippedSocket(eq, System.currentTimeMillis())) return 0;
        int soulSkill = eq.getSoulSkill();
        if (soulSkill <= 0 || (skillId > 0 && skillId != soulSkill)) {
            return 0;
        }
        if (!chr.tryConsumeSoul(SOUL_SKILL_COST)) return 0;
        chr.reapplyLocalStats();
        return soulSkill;
    }
}
