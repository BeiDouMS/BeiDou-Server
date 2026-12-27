/*
 * This file is part of the HeavenMS MapleStory Server, commands OdinMS-based
 * Copyleft (L) 2016 - 2019 RonanLana
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation version 3 as published by
 * the Free Software Foundation. You may not use, modify or distribute
 * this program under any other version of the GNU Affero General Public
 * License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.gms.client.command.commands.gm2;

import org.gms.client.Client;
import org.gms.client.Character;
import org.gms.client.command.Command;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.combat.element.ElementCode;
import org.gms.combat.element.ElementalEnchantService;
import org.gms.combat.element.ElementalSnapshot;
import org.gms.util.I18nUtil;

/**
 * 元素属性伤害系统 GM 调试命令：
 * <pre>
 *   !elem status
 *   !elem unlock &lt;all|1..6&gt;
 *   !elem switch &lt;0..6&gt;
 *   !elem enchant &lt;slot_or_weapon&gt; &lt;1..6&gt; &lt;power&gt; [penBp] [bonusBp] [weakBp] [tier]
 *   !elem set &lt;1..6&gt; &lt;power&gt;
 *   !elem clear [slot_or_weapon]
 * </pre>
 */
public class ElemCommand extends Command {
    {
        setDescription(I18nUtil.getMessage("ElemCommand.description"));
    }

    @Override
    public void execute(Client c, String[] params) {
        Character chr = c.getPlayer();
        ElementalEnchantService service = ElementalEnchantService.getInstance();
        if (service == null) {
            chr.dropMessage(5, I18nUtil.getMessage("elemental.serviceUnavailable"));
            return;
        }
        if (params.length < 1) {
            chr.dropMessage(5, I18nUtil.getMessage("ElemCommand.usage"));
            return;
        }
        String sub = params[0].toLowerCase();
        switch (sub) {
            case "status" -> {
                ElementalSnapshot snap = service.getSnapshot(chr);
                chr.dropMessage(5, I18nUtil.getMessage("ElemCommand.status",
                        snap.getActiveElem(), Integer.toHexString(snap.getEffectiveUnlockedMask() & 0xFF),
                        snap.getEffectivePower(), snap.getEffectivePenBp(), snap.getResonanceCount(),
                        snap.getResonanceTier(), snap.getEffectiveBonusRatioBp(), snap.getEffectiveWeakBonusBp()));
            }
            case "unlock" -> {
                if (params.length < 2) {
                    chr.dropMessage(5, I18nUtil.getMessage("ElemCommand.usage"));
                    return;
                }
                if ("all".equalsIgnoreCase(params[1])) {
                    service.unlockAll(chr);
                    chr.dropMessage(5, I18nUtil.getMessage("ElemCommand.unlockAll"));
                } else {
                    ElementCode code = parseElem(params[1]);
                    if (code == null || !code.isElemental()) {
                        chr.dropMessage(5, I18nUtil.getMessage("ElemCommand.invalidElem"));
                        return;
                    }
                    service.unlockElement(chr, code);
                    chr.dropMessage(5, I18nUtil.getMessage("ElemCommand.unlockOne", code.getCode(), code.getWzChar()));
                }
            }
            case "switch" -> {
                if (params.length < 2) {
                    chr.dropMessage(5, I18nUtil.getMessage("ElemCommand.usage"));
                    return;
                }
                int code = parseInt(params[1], -1);
                if (code < 0 || code > 6) {
                    chr.dropMessage(5, I18nUtil.getMessage("ElemCommand.invalidElem"));
                    return;
                }
                boolean ok = service.switchElement(chr, (byte) code);
                chr.dropMessage(5, ok ? I18nUtil.getMessage("ElemCommand.switchOk", code)
                        : I18nUtil.getMessage("ElemCommand.switchFail", code));
            }
            case "enchant" -> {
                // !elem enchant weapon 1 80 1500 1500 500 3
                if (params.length < 4) {
                    chr.dropMessage(5, I18nUtil.getMessage("ElemCommand.usage"));
                    return;
                }
                Equip equip = findEquip(chr, params[1]);
                ElementCode code = parseElem(params[2]);
                if (equip == null || code == null || !code.isElemental()) {
                    chr.dropMessage(5, I18nUtil.getMessage("ElemCommand.noTarget"));
                    return;
                }
                int power = Math.max(0, parseInt(params[3], 0));
                int penBp = params.length > 4 ? parseInt(params[4], 1500) : 1500;
                int bonusBp = params.length > 5 ? parseInt(params[5], 1500) : 1500;
                int weakBp = params.length > 6 ? parseInt(params[6], 500) : 500;
                int tier = params.length > 7 ? parseInt(params[7], 3) : 3;
                service.enchantEquip(chr, equip, code, power, penBp, bonusBp, weakBp, tier);
                chr.dropMessage(5, I18nUtil.getMessage("ElemCommand.enchantOk", equip.getItemId(),
                        code.getCode(), power));
            }
            case "set" -> {
                if (params.length < 3) {
                    chr.dropMessage(5, I18nUtil.getMessage("ElemCommand.usage"));
                    return;
                }
                ElementCode code = parseElem(params[1]);
                int power = Math.max(0, parseInt(params[2], 0));
                if (code == null || !code.isElemental()) {
                    chr.dropMessage(5, I18nUtil.getMessage("ElemCommand.invalidElem"));
                    return;
                }
                int count = 0;
                Inventory equipped = chr.getInventory(InventoryType.EQUIPPED);
                if (equipped != null) {
                    for (Item item : equipped.list()) {
                        if (item instanceof Equip eq) {
                            service.enchantEquip(chr, eq, code, power, 1500, 1500, 500, 3);
                            count++;
                        }
                    }
                }
                chr.dropMessage(5, I18nUtil.getMessage("ElemCommand.setAllOk", count, code.getCode(), power));
            }
            case "clear" -> {
                Inventory equipped = chr.getInventory(InventoryType.EQUIPPED);
                if (equipped == null) {
                    return;
                }
                int count = 0;
                if (params.length > 1) {
                    Equip eq = findEquip(chr, params[1]);
                    if (eq != null) {
                        service.clearEnchant(chr, eq);
                        count = 1;
                    }
                } else {
                    for (Item item : equipped.list()) {
                        if (item instanceof Equip eq) {
                            service.clearEnchant(chr, eq);
                            count++;
                        }
                    }
                }
                chr.dropMessage(5, I18nUtil.getMessage("ElemCommand.clearOk", count));
            }
            default -> chr.dropMessage(5, I18nUtil.getMessage("ElemCommand.usage"));
        }
    }

    private static Equip findEquip(Character chr, String token) {
        Inventory equipped = chr.getInventory(InventoryType.EQUIPPED);
        if (equipped == null) {
            return null;
        }
        short slot = (short) parseInt(token, Integer.MIN_VALUE);
        if (slot < 0) {
            Item bySlot = equipped.getItem(slot);
            if (bySlot instanceof Equip eq) {
                return eq;
            }
        }
        if ("weapon".equalsIgnoreCase(token) || "1".equals(token)) {
            Item weapon = equipped.getItem((short) -1);
            if (weapon instanceof Equip eq) {
                return eq;
            }
        }
        for (Item item : equipped.list()) {
            if (item instanceof Equip eq && ("weapon".equalsIgnoreCase(token)
                    && org.gms.constants.inventory.ItemConstants.isWeapon(eq.getItemId()))) {
                return eq;
            }
        }
        return null;
    }

    private static ElementCode parseElem(String s) {
        if (s == null || s.isEmpty()) {
            return null;
        }
        int code = parseInt(s, -1);
        if (code >= 0 && code <= 6) {
            return ElementCode.fromCode(code);
        }
        return ElementCode.fromWzChar(s.charAt(0));
    }

    private static int parseInt(String s, int fallback) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
