/*
 * 火花（NirvanaFlame）战斗属性来源 —— 197 TMS280 火花移植，s9 数据层。
 */
package org.gms.combat.provider;

import org.gms.client.Character;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.NirvanaFlame;
import org.gms.combat.stat.CombatStatModifier;
import org.gms.combat.stat.CombatStatSource;
import org.gms.combat.stat.CombatStatType;

import java.util.ArrayList;
import java.util.List;

/**
 * 火花 20 维属性 → 战斗 Modifier 映射（只映射百分比乘区）。
 *
 * <p><b>无法映射的属性（明确边界，勿臆造）：</b>
 * <ul>
 *   <li>固定值属性 nwatk/nmatk/nstr/ndex/nint/nluk/nhp/nmp/nwdef/nmdef/
 *       nacc/navoid/nhands/nspeed/njump —— 由装备基础属性层消费，非百分比乘区，
 *       CombatStatType 只有百分比键，本 Provider 不产出 Modifier；</li>
 *   <li>nallStat（全属性%）—— 由 Character.recalcEquipStats() 在装备基础属性层按
 *       装备基础属性 + 火花固定值 + 星之力固定属性的百分比放大生效，不进百分比乘区；</li>
 *   <li>nignorePDR 在 197 语义为「无视防御率%」整数值，映射 IGNORE_PDR
 *       （MULTIPLICATIVE_IGNORE 叠加规则由 CombatStatResolver 处理）。</li>
 * </ul>
 *
 * <p>映射表（197 原生字段 → s9 键）：
 * nbossDamage → BOSS_DAM_R；nignorePDR → IGNORE_PDR；ntotalDamage → DAM_R。
 * sourceId 带槽位，避免多件装备同来源混淆（与 EnhanceStatProvider 一致）。
 */
public final class FlameStatProvider implements CombatStatProvider {

    @Override
    public List<CombatStatModifier> provide(Character chr) {
        List<CombatStatModifier> out = new ArrayList<>();
        if (chr == null) {
            return out;
        }
        for (Item item : chr.getInventory(InventoryType.EQUIPPED)) {
            if (!(item instanceof Equip eq)) {
                continue;
            }
            NirvanaFlame f = eq.getNirvanaFlame();
            if (f == null) {
                // 理论上 Equip 字段默认为零值容器，这里只是防御性短路
                continue;
            }
            String src = "flame:slot" + item.getPosition();
            // 19 个字段里只有 3 个能在 s9 CombatStatType 找到对应百分比键
            addIfPositive(out, CombatStatType.BOSS_DAM_R, f.getNbossDamage(), CombatStatSource.EQUIP, src + ":boss");
            addIfPositive(out, CombatStatType.IGNORE_PDR, f.getNignorePDR(), CombatStatSource.EQUIP, src + ":ignorePdr");
            addIfPositive(out, CombatStatType.DAM_R, f.getNtotalDamage(), CombatStatSource.EQUIP, src + ":total");
            // nallStat 已在 Character.recalcEquipStats() 参与装备基础属性加成（见类注释）。
        }
        return out;
    }

    private static void addIfPositive(List<CombatStatModifier> out, CombatStatType type, int value,
                                      CombatStatSource source, String sourceId) {
        if (value > 0) {
            out.add(new CombatStatModifier(type, value, source, sourceId));
        }
    }
}
