package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.client.inventory.InventoryType;
import org.gms.server.life.Element;

import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 根据 TMS282.5 角色核心清单登记。母技、触发形态及已有独立入口分开，不能靠学到隐藏编号来绕过。 */
enum VSkillRule {
    DEATH_FAULT(400011027, Job.HERO, 0),
    INSTINCT(400011073, Job.HERO, 20000),
    UNITY(400011003, Job.PALADIN, 0),
    HAMMER(400011052, Job.PALADIN, 0),
    THOR(400011131, Job.PALADIN, 2600),
    BEHOLDER(400011054, Job.DARKKNIGHT, 3000),
    DARK_AURA(400011047, Job.DARKKNIGHT, 40000),
    PUNISHER(400021001, Job.FP_ARCHMAGE, 20000),
    NOVA(400021028, Job.FP_ARCHMAGE, 12500),
    IFRIT(400021066, Job.FP_ARCHMAGE, 3000),
    ICE_AGE(400021002, Job.IL_ARCHMAGE, 20000),
    THUNDER_BREAK(400021030, Job.IL_ARCHMAGE, 2600),
    JUPITER(400021094, Job.IL_ARCHMAGE, 40000),
    PEACEMAKER(400021070, Job.BISHOP, 3360),
    RAIN(400031002, Job.BOWMASTER, 0),
    AFTERIMAGE(400031020, Job.BOWMASTER, 30000),
    QUIVER(400031028, Job.BOWMASTER, 40000),
    SILHOUETTE(400031053, Job.BOWMASTER, Integer.MAX_VALUE),
    TRUE_SNIPE(400031006, Job.MARKSMAN, 3000),
    MAGAZINE(400031055, Job.MARKSMAN, 60000),
    SPREAD(400041001, Job.NIGHTLORD, 0),
    THROWING_TALISMAN(400041061, Job.NIGHTLORD, 60000),
    ASSAULT(400041002, Job.SHADOWER, 4000),
    EVISCERATE(400041025, Job.SHADOWER, 1800),
    FORMATION(400041069, Job.SHADOWER, 5500),
    PHANTOM(400041075, Job.BLADE_MASTER, 1800),
    LORD(400051002, Job.BUCCANEER, 0),
    DASH(400051042, Job.BUCCANEER, 500),
    DEAD_EYE(400051021, Job.CORSAIR, 3480),
    ELYSION(400011055, Job.DAWNWARRIOR4, 30000),
    FLARE(400011048, Job.DAWNWARRIOR4, 1150),
    FLAME(400021042, Job.BLAZEWIZARD4, 18000),
    GALE(400031003, Job.WINDARCHER4, 10000),
    WIND_SPIRIT(400031022, Job.WINDARCHER4, 8000),
    WIND_WALL(400031030, Job.WINDARCHER4, 30000),
    SPEAR(400041008, Job.NIGHTWALKER4, 30000),
    SERVANT(400041028, Job.NIGHTWALKER4, 20000),
    SHADOW_BITE(400041037, Job.NIGHTWALKER4, 1200),
    LIGHTNING(400051007, Job.THUNDERBREAKER4, 0),
    SHARK(400051016, Job.THUNDERBREAKER4, 1000),
    LIGHTNING_SPEAR(400051044, Job.THUNDERBREAKER4, 2150),
    BOLT_COMBO(400051058, Job.THUNDERBREAKER4, 60000),
    ADRENALINE(400011144, Job.ARAN4, 6000),
    AWAKENING(400011146, Job.ARAN4, 6000),
    TIGER(400010070, Job.ARAN4, 800),
    BLIZZARD(400011121, Job.ARAN4, 20000),
    BREAK(400021046, Job.EVAN10, 2500),
    BREATH(400020046, Job.EVAN10, 3000),
    RECALL(400020051, Job.EVAN10, 3000),
    LIMIT(400011015, Job.ZERO, 0),
    JOIN(400011039, Job.ZERO, 4000),
    FLASH(400011098, Job.ZERO, 40000),
    WEAPON(400011134, Job.ZERO, 1800);

    private static final Map<Integer, VSkillRule> IDS = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(skill -> skill.id, Function.identity()));
    final int id;
    final Job job;
    private final int ms;

    VSkillRule(int id, Job job, int ms) {
        this.id = id;
        this.job = job;
        this.ms = ms;
    }

    static VSkillRule of(int id) {
        return IDS.get(id);
    }

    boolean existing() {
        return this == DEATH_FAULT || this == HAMMER;
    }

    boolean child() {
        return this == AWAKENING || this == BREATH || this == RECALL;
    }

    boolean triggered() {
        return this == PHANTOM || this == LIGHTNING_SPEAR || this == FLARE || this == TIGER;
    }

    boolean magic() {
        return switch (job) {
            case FP_ARCHMAGE, IL_ARCHMAGE, BISHOP, BLAZEWIZARD4, EVAN10 -> true;
            default -> false;
        };
    }

    Element element() {
        return switch (this) {
            case IFRIT, PUNISHER, QUIVER, FLAME -> Element.FIRE;
            case ICE_AGE, ADRENALINE, AWAKENING, BLIZZARD -> Element.ICE;
            case LIGHTNING, THUNDER_BREAK, JUPITER, LIGHTNING_SPEAR, BOLT_COMBO -> Element.LIGHTING;
            case NOVA -> Element.POISON;
            case SPEAR, SHADOW_BITE -> Element.DARKNESS;
            case UNITY, THOR, PEACEMAKER -> Element.HOLY;
            default -> Element.NEUTRAL;
        };
    }

    boolean ignoresReflection() {
        return switch (this) {
            case INSTINCT, THOR, BEHOLDER, DARK_AURA, PUNISHER, NOVA, IFRIT, ICE_AGE, THUNDER_BREAK,
                    JUPITER, PEACEMAKER, AFTERIMAGE, QUIVER, SILHOUETTE, TRUE_SNIPE, FORMATION, PHANTOM, FLARE,
                    FLAME, GALE, WIND_SPIRIT, SPEAR, LIGHTNING, SHARK, LIGHTNING_SPEAR, BOLT_COMBO,
                    ADRENALINE, AWAKENING, BLIZZARD, DEAD_EYE, BREAK, BREATH, RECALL, FLASH, WEAPON -> true;
            default -> false;
        };
    }

    int duration(StatEffect cost) {
        return ms > 0 ? ms : cost.getDuration();
    }

    boolean accepts(Character owner) {
        if (owner.getJob() != job && !(job == Job.EVAN10 && owner.getJob() == Job.EVAN9)) return false;
        var equipped = owner.getInventory(InventoryType.EQUIPPED);
        var weapon = equipped.getItem((short) -11);
        if (weapon == null) return false;
        int type = weapon.getItemId() / 10000;
        return switch (job) {
            case HERO -> type == 130 || type == 131 || type == 140 || type == 141;
            case PALADIN -> type == 130 || type == 132 || type == 140 || type == 142;
            case DARKKNIGHT -> type == 143 || type == 144;
            case ARAN4 -> type == 144;
            case DAWNWARRIOR4 -> type == 130 || type == 140;
            case MARKSMAN -> type == 146;
            case BOWMASTER, WINDARCHER4 -> type == 145;
            case BLADE_MASTER -> {
                var blade = equipped.getItem((short) -10);
                yield type == 133 && blade != null && blade.getItemId() / 10000 == 134;
            }
            case SHADOWER -> type == 133;
            case NIGHTLORD, NIGHTWALKER4 -> type == 147;
            case BUCCANEER, THUNDERBREAKER4 -> type == 148 || type == 139;
            case CORSAIR -> type == 149;
            case ZERO -> type == 156 || type == 157;
            default -> magic() && (type == 137 || type == 138);
        };
    }
}
