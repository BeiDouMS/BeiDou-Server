package org.gms.combat.element;

import org.gms.server.life.ElementalEffectiveness;
import org.gms.server.life.MonsterHit;

import java.util.function.Function;

/** 普通攻击及服务器脉冲传入已结算、封顶后的主伤。剥离一次主段倍率，再交由原公式结算独立追伤。 */
public final class ElementalSettledDamage {
    private ElementalSettledDamage() {}

    /** 只以本次实扣作为追伤基数，最后一击不再对已击杀目标追加伤害。 */
    public static ElementalDamageResult resolve(ElementalSnapshot snapshot, ElementCode skill, ElementCode charge,
                                                MonsterHit main, Function<ElementCode, ElementalEffectiveness> effectiveness,
                                                ElementalConfig config) {
        return resolve(snapshot, skill, charge, main.killed() ? 0 : main.damage(), effectiveness, config);
    }

    public static ElementalDamageResult resolve(ElementalSnapshot snapshot, ElementCode skill, ElementCode charge,
                                                long dealt, Function<ElementCode, ElementalEffectiveness> effectiveness,
                                                ElementalConfig config) {
        var main = ElementalDamageResolver.resolve(snapshot, skill, charge, 0, effectiveness, config);
        double multiplier = main.getMainMult();
        if (dealt <= 0 || multiplier <= 0 || !Double.isFinite(multiplier) || main.getActiveElemCode() == 0) return main;
        long base = Math.max(1, Math.round(dealt / multiplier));
        return ElementalDamageResolver.resolve(snapshot, skill, charge, base, effectiveness, config);
    }
}
