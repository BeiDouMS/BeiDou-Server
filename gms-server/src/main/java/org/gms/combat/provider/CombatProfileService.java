package org.gms.combat.provider;

import org.gms.client.Character;
import org.gms.combat.stat.CombatStatModifier;
import org.gms.combat.stat.CombatStatProfile;
import org.gms.combat.stat.CombatStatCaps;
import org.gms.combat.stat.CombatStatResolver;
import org.gms.server.setitem.SetBonus;

import java.util.ArrayList;
import java.util.List;

/**
 * 多来源 Modifier → Profile 聚合入口。
 *
 * <p>高扩展：{@link #EXTRA_PROVIDERS} 是注册表，新增来源只需 register 一个
 * {@link CombatStatProvider} 实现，无需改公式层。套装来源因需复用预计算 SetBonus（避免重复扫描装备），
 * 单独处理。
 */
public final class CombatProfileService {
    // cap 动态读 GameConfig（键缺失/无 Spring 时 CombatStatCaps 内部回退 defaults）
    private static final CombatStatResolver RESOLVER = new CombatStatResolver(CombatStatCaps.fromGameConfig());
    private static final List<CombatStatProvider> EXTRA_PROVIDERS = new ArrayList<>();

    static {
        // 当前均为占位 Provider（零值短路）；规则表就位后逐步填充真实实现。
        register(new EnhanceStatProvider());
        register(new PotentialStatProvider());
        // 2026-11-25 197 TMS280 火花移植：火花百分比乘区（boss/无视/总伤害）。
        register(new FlameStatProvider());
        // 2026-12-23 高版本强化第三批：灵魂宝珠百分比词条生效
        register(new SoulStatProvider());
        // 2026-12-23 高版本强化第三批：V 矩阵强化核心终伤 / 无视防御
        register(new VCoreStatProvider());
        register(new CarryItemStatProvider());
        register(new TalentStatProvider());
        register(new CannoneerStatProvider());
        register(new BuffStatProvider());
        // 2026-12-24 元素属性伤害系统：9 件共鸣的属性层加成（属强/穿透/追伤由独立结算器处理）
        register(new ElementalCombatProvider());
    }

    private CombatProfileService() {}

    public static void register(CombatStatProvider provider) {
        if (provider != null) {
            EXTRA_PROVIDERS.add(provider);
        }
    }

    public static List<CombatStatModifier> collect(Character chr) {
        return collect(chr, null);
    }

    /** @param precomputedSetBonus 非 null 时复用，避免再次扫描装备判定套装。 */
    public static List<CombatStatModifier> collect(Character chr, SetBonus precomputedSetBonus) {
        List<CombatStatModifier> mods = new ArrayList<>();
        if (precomputedSetBonus != null) {
            SetBonusStatProvider.appendFromSetBonus(mods, precomputedSetBonus, "set:total");
        } else {
            mods.addAll(SetBonusStatProvider.provide(chr));
        }
        for (CombatStatProvider p : EXTRA_PROVIDERS) {
            mods.addAll(p.provide(chr));
        }
        return mods;
    }

    public static CombatStatProfile resolve(Character chr) {
        return RESOLVER.resolve(collect(chr, null));
    }

    public static CombatStatProfile resolve(Character chr, SetBonus precomputedSetBonus) {
        return RESOLVER.resolve(collect(chr, precomputedSetBonus));
    }
}
