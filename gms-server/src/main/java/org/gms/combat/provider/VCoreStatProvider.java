/*
 * V 矩阵强化核心战斗属性来源 —— 2026-12-23 高版本强化重构第三批。
 *
 * 强化核心每级 +2% 最终伤害（满 60 级 +120%），≥40 级额外 +20% 无视防御。
 * 按技能维度聚合到 CombatStatProfile，经 0x175 面板与 DamageCalculator 生效。
 */
package org.gms.combat.provider;

import org.gms.client.Character;
import org.gms.combat.stat.CombatStatModifier;
import org.gms.combat.stat.CombatStatSource;
import org.gms.combat.stat.CombatStatType;
import org.gms.service.VCoreService;

import java.util.ArrayList;
import java.util.List;

/** V 矩阵强化核心 → FINAL_DAM_R / IGNORE_PDR Modifier。 */
public final class VCoreStatProvider implements CombatStatProvider {

    @Override
    public List<CombatStatModifier> provide(Character chr) {
        List<CombatStatModifier> out = new ArrayList<>();
        if (chr == null) {
            return out;
        }
        org.gms.service.VCoreSpecial.modifiers(chr, out);
        int chrId = chr.getId();
        int fd = VCoreService.getBoostFinalDamagePercent(chrId, 0);
        if (fd > 0) {
            out.add(new CombatStatModifier(CombatStatType.FINAL_DAM_R, fd,
                    CombatStatSource.SKILL_PASSIVE, "vcore:enchant:finalDamage"));
        }
        int ignorePdr = VCoreService.getBoostIgnorePdr(chrId, 0);
        if (ignorePdr > 0) {
            out.add(new CombatStatModifier(CombatStatType.IGNORE_PDR, ignorePdr,
                    CombatStatSource.SKILL_PASSIVE, "vcore:enchant:ignorePdr"));
        }
        return out;
    }
}
