package org.gms.net.server.channel.handlers;

import java.util.WeakHashMap;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.InventoryType;
import org.gms.net.packet.InPacket;
import org.gms.server.SoulActive;
import org.gms.server.SoulRules;
import org.gms.util.I18nUtil;
import org.gms.server.SoulWeaponService;

/** 不信任客户端发来的武器、索引和充能。提交前和扣费锁内均核对目标。 */
public record SoulRequest(int weapon, short previous, long sequence) {
    private static final WeakHashMap<Client,Long> LAST = new WeakHashMap<>();

    static SoulRequest accept(InPacket packet, Client client) {
        if (packet.available() != 14) return null;
        var r = new SoulRequest(packet.readInt(), packet.readShort(), packet.readLong());
        if (r.weapon <= 0 || r.sequence <= 0) return null;
        synchronized (LAST) {
            if (r.sequence <= LAST.getOrDefault(client, 0L)) return null;
            LAST.put(client, r.sequence);
        }
        return r;
    }

    boolean matches(Equip equip) {
        // Both opening and replacing a socket must satisfy the same requirements.
        return equip != null && equip.getItemId() == weapon && SoulRules.wire(equip) == previous
                && equip.getPosition() > 0 && SoulRules.weaponLevel(equip) >= 75
                && (equip.getExpiration() == -1 || equip.getExpiration() > System.currentTimeMillis());
    }

    public static void status(Character chr) {
        var item = chr.getInventory(InventoryType.EQUIPPED).getItem((short)-11);
        if (!(item instanceof Equip eq) || eq.getSoulEnchanter() <= 0) {
            chr.dropMessage(5, I18nUtil.getMessage("soul.status.unopened"));
            return;
        }
        long now = System.currentTimeMillis();
        if (!SoulRules.usable(eq, now)) {
            chr.dropMessage(5, I18nUtil.getMessage("soul.status.invalid"));
            return;
        }
        var m = SoulRules.binding(eq);
        int charge = chr.getSoulCharge();
        String title = m != null ? m.name() : I18nUtil.getMessage(
                SoulRules.wire(eq) == SoulRules.SOCKET_ONLY ? "soul.status.empty" : "soul.status.legacy");
        chr.dropMessage(5, I18nUtil.getMessage("soul.status.summary", title, Integer.toString(charge),
                Integer.toString(SoulWeaponService.SOUL_CHARGE_MAX), SoulWeaponService.chargeAttackBonus(charge)));
        var opt = SoulRules.option(eq);
        if (opt != null) chr.dropMessage(5, I18nUtil.getMessage("soul.status.option", describe(opt)));
        if (m == null) return;
        var r = SoulActive.equipped(eq, now);
        if (r == null) {
            chr.dropMessage(5, I18nUtil.getMessage(m.skill() == 0 ? "soul.status.passive" : "soul.status.invalid"));
            return;
        }
        String state;
        long cooldown = 0;
        for (var entry : chr.getAllCooldowns()) {
            if (entry.skillId == r.id()) {
                // Character keeps the original start and duration, including restored cooldowns.
                cooldown = Math.max(1L, (entry.startTime + entry.length - now + 999L) / 1000L);
                break;
            }
        }
        if (cooldown > 0) state = I18nUtil.getMessage("soul.status.remaining", cooldown);
        else if (charge < r.cost()) state = I18nUtil.getMessage("soul.status.short", r.cost() - charge);
        else state = I18nUtil.getMessage("soul.status.ready");
        chr.dropMessage(5, I18nUtil.getMessage("soul.status.cost", r.cost(), r.cooldown()) + " " + state);
    }

    static String describe(SoulWeaponService.SoulOption o) {
        String key = switch (o.key()) {
            case "strRate" -> "str";
            case "dexRate" -> "dex";
            case "intRate" -> "int";
            case "lukRate" -> "luk";
            case "hpRate" -> "hp";
            case "mpRate" -> "mp";
            case "attackPercent" -> "watk";
            case "magicAttackPercent" -> "matk";
            case "allStatPercent" -> "all";
            default -> o.key();
        };
        String name = I18nUtil.getMessage("soul.status." + key);
        boolean pct = o.key().endsWith("Rate") || o.key().endsWith("Percent")
                || o.key().equals("ignorePdr") || o.key().equals("bossDamage") || o.key().equals("damage");
        return name + " +" + o.value() + (pct ? "%" : "");
    }
}
