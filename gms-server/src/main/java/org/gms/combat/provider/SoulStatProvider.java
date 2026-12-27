/*
 * 灵魂武器战斗属性来源 —— 2026-12-23 高版本装备强化重构第三批。
 *
 * 由 SoulWeaponService.SOUL_OPTIONS 词条池驱动：已装备武器且解锁灵魂槽时，
 * 按 soulOption 将百分比词条映射为 CombatStatModifier，固定攻魔词条
 * （watk/matk）已在 Character.recalcEquipStats() 随装备基础属性层累加。
 */
package org.gms.combat.provider;

import org.gms.client.Character;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.combat.stat.CombatStatModifier;
import org.gms.combat.stat.CombatStatSource;
import org.gms.combat.stat.CombatStatType;
import org.gms.constants.inventory.ItemConstants;
import org.gms.server.SoulRules;
import org.gms.server.SoulWeaponService.SoulOption;

import java.util.ArrayList;
import java.util.List;

/** 灵魂宝珠百分比词条 → CombatStatModifier（固定攻魔见 Character.recalcEquipStats）。 */
public final class SoulStatProvider implements CombatStatProvider {

    @Override
    public List<CombatStatModifier> provide(Character chr) {
        List<CombatStatModifier> out = new ArrayList<>();
        if (chr == null) {
            return out;
        }
        for (Item item : chr.getInventory(InventoryType.EQUIPPED)) {
            if (!(item instanceof Equip eq) || !ItemConstants.isWeapon(eq.getItemId())) {
                continue;
            }
            if (eq.getSoulOption() <= 0 || !SoulRules.usable(eq, System.currentTimeMillis())) {
                continue;
            }
            SoulOption opt = SoulRules.option(eq);
            if (opt == null || opt.value() <= 0) {
                continue;
            }
            CombatStatType type = switch (opt.key()) {
                case "attackPercent" -> CombatStatType.PAD_R;
                case "magicAttackPercent" -> CombatStatType.MAD_R;
                case "bossDamage" -> CombatStatType.BOSS_DAM_R;
                case "ignorePdr" -> CombatStatType.IGNORE_PDR;
                case "critRate" -> CombatStatType.CRIT_RATE;
                case "damage" -> CombatStatType.DAM_R;
                // 固定 watk/matk 由 Character.recalcEquipStats() 计入基础攻魔，不进百分比乘区
                default -> null;
            };
            if (type != null) {
                out.add(new CombatStatModifier(type, opt.value(), CombatStatSource.EQUIP,
                        "soul:slot" + item.getPosition() + ":option" + opt.id()));
            }
        }
        return out;
    }
}
