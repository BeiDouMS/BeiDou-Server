package org.gms.combat.provider;

import org.gms.client.Character;
import org.gms.combat.element.ElementalEnchantService;
import org.gms.combat.element.ElementalSnapshot;
import org.gms.combat.stat.CombatStatModifier;
import org.gms.combat.stat.CombatStatSource;
import org.gms.combat.stat.CombatStatType;

import java.util.ArrayList;
import java.util.List;

/**
 * 元素共鸣属性接入 CombatStatProfile（3/6/9 共鸣只提供可被通用属性层表达的加成；
 * 属强/穿透/克制/追伤倍率由 {@link org.gms.combat.element.ElementalDamageResolver} 独立结算，
 * 避免与既有伤害公式重复相乘）。
 */
public final class ElementalCombatProvider implements CombatStatProvider {

    @Override
    public List<CombatStatModifier> provide(Character chr) {
        List<CombatStatModifier> out = new ArrayList<>();
        ElementalEnchantService service = ElementalEnchantService.getInstance();
        if (chr == null || service == null) {
            return out;
        }
        ElementalSnapshot snap = service.getSnapshot(chr);
        // 9 件共鸣的 +15% 克制加成已由 ElementalDamageResolver 单独作用于克制段，
        // 不重复叠加通用 DAM_R，避免非元素伤害也被放大。
        if (snap.getResonanceTier() < 0) {
            out.add(new CombatStatModifier(CombatStatType.DAM_R, 0, CombatStatSource.EQUIP,
                    "elemental:resonance"));
        }
        return out;
    }
}
