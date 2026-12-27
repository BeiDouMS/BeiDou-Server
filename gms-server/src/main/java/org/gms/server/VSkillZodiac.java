package org.gms.server;

import org.gms.client.SkillFactory;
import org.gms.constants.skills.Evan;
import org.gms.server.life.Element;

import java.util.HashSet;
import java.util.Set;

/** 282 星宮射線。状态限于单座法阵，由所属 VSkillCast 的锁保护。 */
final class VSkillZodiac {
    private static final int MAX = 25;
    // 400021073/skillList2 的属性技。派生技按其自身 ID 去重，不按元素或目标去重。
    private static final Set<Integer> ELEMENTAL = Set.of(
            22111011, 22110025, 22141011, 22140023, 22140024, 22171062, 22171063,
            22170093, 22170094, 22170066, 22170067, 22171095, 22171083,
            400021012, 400020046, 400020051, 500061041,
            22201004, 22201005, 22201002, 22201006, 22200008, 22200009, 22201010,
            22200013, 22200014, 22201011);
    private final Set<Integer> used = new HashSet<>();
    private int power;

    /** 普通攻击只接收龙神的已结算技能。不能通过此入口认领受管五转波次。 */
    boolean ordinary(int skill) {
        if (power >= MAX) return false;
        int book = skill / 10000;
        if (book != 2200 && (book < 2210 || book > 2218) && book != 2220 && skill != 500061041) return false;
        var template = SkillFactory.getSkill(skill);
        if (template == null) return false;
        // 保留 083 旧十转攻击的模板属性。282 的魔力爆裂等普通魔法不依赖旧模板分类。
        boolean elemental = switch (skill) {
            case Evan.MAGIC_MISSILE, Evan.FIRE_CIRCLE, Evan.LIGHTNING_BOLT, Evan.ICE_BREATH,
                    Evan.MAGIC_FLARE, Evan.DRAGON_THRUST, Evan.FIRE_BREATH, Evan.KILLER_WINGS,
                    Evan.EARTHQUAKE, Evan.PHANTOM_IMPRINT, Evan.ILLUSION, Evan.FLAME_WHEEL,
                    Evan.BLAZE, Evan.DARK_FOG -> {
                var element = template.getElement();
                yield element != null && element != Element.NEUTRAL && element != Element.PHYSICAL;
            }
            default -> ELEMENTAL.contains(skill);
        };
        return add(skill, elemental);
    }

    /** 服务端波次只在实扣后调用一次。首波落空时，不把其属性顺延到下一波。 */
    boolean wave(int skill, int index) {
        if (power >= MAX) return false;
        return switch (skill) {
            case 400021012 -> index >= 0 && index < 4 && add(skill, index == 0);
            case 400021046, 400020046, 400020051 -> index == 0 && add(skill, ELEMENTAL.contains(skill));
            default -> false;
        };
    }

    private boolean add(int skill, boolean elemental) {
        if (elemental && !used.add(skill)) return false;
        power += elemental ? 3 : 1;
        return power >= MAX;
    }
}
