package org.gms.combat.provider;

import org.gms.client.Character;
import org.gms.combat.stat.CombatStatModifier;

import java.util.ArrayList;
import java.util.List;

/**
 * 装备强化战斗属性来源。
 *
 * <p>星之力每星固定属性已由 {@code StarForceStatTable} 通过 {@code Character.recalcEquipStats()}
 * 按 reqLevel / 武器防具 / 极真 / 星数累加到基础属性层；原「每星 +1% PAD_R/MAD_R」临时占位
 * 逻辑已关闭，避免与真实固定属性叠加失真。spark/soul 词条数值表缺失，仍显式预留。</p>
 */
public final class EnhanceStatProvider implements CombatStatProvider {

    /** 星之力属性已走真实固定属性表，本 Provider 的百分比占位开关关闭（保留类入口以兼容 ProfileService）。 */
    private static final boolean ENABLE_PLACEHOLDER = false;

    @Override
    public List<CombatStatModifier> provide(Character chr) {
        return new ArrayList<>();
    }
}
