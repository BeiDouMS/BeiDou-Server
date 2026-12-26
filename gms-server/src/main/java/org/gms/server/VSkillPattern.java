package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.client.inventory.InventoryType;

import java.awt.Point;

/**
 * 282.5 的主动形态。这里只列 S9 已有职业并且 XY 支持阶段回放的编号。
 * 预备、间隔与次数来自 prepare.time、common、summon 和 multiAttackInfo；
 * 伤害、段数、目标数、消耗与冷却按加载后的技能等级取值。时间单位为毫秒。
 */
enum VSkillPattern {
    SOUL(400011001, Job.HERO, 990, 420, 0),
    FIXED_SOUL(400011002, Job.HERO, 990, 1000, 0),
    SNOW(400021067, Job.IL_ARCHMAGE, 810, 810, 0),
    OMEN(400041038, Job.NIGHTLORD, 1530, 990, 0, 720),
    VORTEX(400021095, Job.EVAN10, 780, 360, 49),
    CROSS(400011072, Job.PALADIN, 900, 150, 0),
    CYCLONE(400011068, Job.DARKKNIGHT, 150, 140, 26, 150, 30, 30, 30, 30, 30, 30, 30),
    TEMPEST(400041006, Job.BLADE_MASTER, 120, 50, 40),
    PUNCH(400051070, Job.BUCCANEER, 240, 240, 0, 120, 720, 240, 180, 90, 90, 90, 90, 90, 90, 90, 90, 90, 90),
    BARRAGE(400051006, Job.CORSAIR, 180, 120, 0),
    INFERNO(400021072, Job.BLAZEWIZARD4, 240, 120, 40),
    RAPID(400041059, Job.NIGHTWALKER4, 120, 120, 0, 180),
    SONIC(400041039, Job.SHADOWER, 240, 100, 0),
    DIVINE(400021086, Job.BISHOP, 240, 240, 0),
    ECLIPSE(400011088, Job.DAWNWARRIOR4, 450, 470, 0, 1410, 120, 120, 120, 120),
    SPLIT(400031015, Job.MARKSMAN, 0, 0, 0),
    PRAYER(400021003, Job.BISHOP, 2000, 2000, 0),
    ANGEL(400021032, Job.BISHOP, 660, 3000, 0),
    ZODIAC(400021073, Job.EVAN10, 0, 120, 0),
    SALAMANDER(400021092, Job.BLAZEWIZARD4, 0, 360, 0),
    SHADOW(400041095, Job.NIGHTWALKER4, 0, 0, 0),
    TRIGGER(400051073, Job.CORSAIR, 360, 180, 7);

    final int id;
    final Job job;
    final int prepare;
    final int interval;
    final int pulseLimit;
    private final int[] finish;
    private static final VSkillPattern[] ALL = values();

    VSkillPattern(int id, Job job, int prepare, int interval, int pulseLimit, int... finish) {
        this.id = id;
        this.job = job;
        this.prepare = prepare;
        this.interval = interval;
        this.pulseLimit = pulseLimit;
        this.finish = finish;
    }

    static VSkillPattern of(int id) {
        for (var pattern : ALL) {
            if (pattern.id == id) return pattern;
        }
        return null;
    }

    boolean accepts(Character owner) {
        if (owner.getJob() != job && !((this == VORTEX || this == ZODIAC) && owner.getJob() == Job.EVAN9)) return false;
        var equipped = owner.getInventory(InventoryType.EQUIPPED);
        var weapon = equipped.getItem((short) -11);
        if (weapon == null) return false;
        int type = weapon.getItemId() / 10000;
        return switch (this) {
            case SOUL, FIXED_SOUL -> type == 130 || type == 131 || type == 140 || type == 141;
            case CROSS -> type == 130 || type == 132 || type == 140 || type == 142;
            case CYCLONE -> type == 143 || type == 144;
            case OMEN, RAPID, SHADOW -> type == 147;
            case ECLIPSE -> type == 140 || type == 130;
            case SPLIT -> type == 146;
            case TEMPEST -> {
                var katara = equipped.getItem((short) -10);
                yield type == 133 && katara != null && katara.getItemId() / 10000 == 134;
            }
            case SONIC -> type == 133;
            case PUNCH -> type == 148 || type == 139;
            case BARRAGE, TRIGGER -> type == 149;
            case SNOW, VORTEX, DIVINE, INFERNO, PRAYER, ANGEL, ZODIAC, SALAMANDER -> type == 137 || type == 138;
        };
    }

    boolean magic() {
        return switch (this) {
            case SNOW, VORTEX, DIVINE, INFERNO, PRAYER, ANGEL, ZODIAC, SALAMANDER -> true;
            default -> false;
        };
    }

    boolean ignoresReflection(boolean finishing) {
        return this == TRIGGER || summon() || this == CYCLONE || this == BARRAGE || this == PUNCH && finishing;
    }

    boolean sword() {
        return this == SOUL || this == FIXED_SOUL;
    }

    boolean summon() {
        return switch (this) {
            case SOUL, FIXED_SOUL, SNOW, OMEN, VORTEX, ECLIPSE, SPLIT, ANGEL, ZODIAC, SALAMANDER, SHADOW -> true;
            default -> false;
        };
    }

    boolean fixed() {
        return switch (this) {
            case FIXED_SOUL, SNOW, OMEN, VORTEX, ZODIAC, SHADOW -> true;
            default -> false;
        };
    }

    /** 282 SkillConstants.isCooltimeOnStartSkill 与 Job.handleCancelKeyDownSkill。 */
    boolean coolOnStart() {
        return summon() || this == PRAYER || this == CROSS || this == CYCLONE || this == SONIC;
    }

    boolean hold() {
        return this == CROSS || this == CYCLONE || this == TEMPEST || this == INFERNO || this == DIVINE;
    }

    int source() {
        return sword() ? SOUL.id : id;
    }

    int child() {
        return switch (this) {
            case CYCLONE -> 400011069;
            case PUNCH -> 400051071;
            case RAPID -> 400041060;
            case TEMPEST -> 400040006;
            case ECLIPSE -> 400011089;
            case ANGEL -> 400021033;
            case SPLIT -> 400031016;
            case TRIGGER -> 400051081;
            default -> 0;
        };
    }

    int lifetime(StatEffect effect, int charges) {
        // updatableTime 与技能描述中可按住的时间不同。定时结束按可攻击时间计算。
        return switch (this) {
            case CYCLONE -> 4000;
            case PUNCH -> 2100;
            case SONIC -> 2000;
            case RAPID -> 1200;
            case DIVINE -> 1000 * charges;
            case ZODIAC -> 12_000;
            case TRIGGER -> 2700;
            default -> effect.getDuration();
        };
    }

    int windup() {
        return switch (this) {
            case SOUL, FIXED_SOUL -> 270;
            case SNOW -> 360;
            default -> 0;
        };
    }

    int finishingDelay(int index) {
        return index >= finish.length ? 0 : finish[index];
    }

    int finishDuration() {
        int total = 0;
        for (int delay : finish) total += delay;
        return total;
    }

    int crit() {
        return switch (this) {
            case SOUL, FIXED_SOUL, INFERNO -> 50;
            case CYCLONE, CROSS -> 100;
            default -> 0;
        };
    }

    int ignoreDefense() {
        return switch (this) {
            case CROSS, SONIC, TEMPEST, ZODIAC -> 100;
            case SPLIT -> 25;
            case INFERNO, CYCLONE -> 50;
            default -> 0;
        };
    }

    /** 普通区域来自 common，召唤使用 summon/attack1/info。坐标为面向左侧的相对像素。 */
    boolean contains(Point origin, Point target, boolean left, int phase, boolean bigCross) {
        int x = left ? target.x - origin.x : origin.x - target.x;
        int y = target.y - origin.y;
        boolean end = phase == VSkillCast.FINISH;
        return switch (this) {
            case SOUL -> inside(x, y, -380, -210, 90, 0);
            case FIXED_SOUL -> inside(x, y, -285, -370, 285, 50);
            case SNOW -> inside(x, y, -600, -600, 600, 100);
            case OMEN -> end ? inside(x, y, -400, -650, 400, 50) : inside(x, y, -450, -650, 450, 150);
            case VORTEX -> inside(x, y, -640, -240, 5, 70);
            case CROSS -> bigCross
                    ? inside(x, y, -300, -160, 300, 90) || inside(x, y, -125, -335, 125, 265)
                    : inside(x, y, -210, -100, 210, 30) || inside(x, y, -65, -245, 65, 175);
            case CYCLONE -> end ? inside(x, y, -575, -350, 5, 15) : inside(x, y, -650, -400, 100, 15);
            case TEMPEST -> phase == VSkillCast.OPEN
                    ? inside(x, y, -665, -250, 0, 45) : inside(x, y, -515, -255, 20, 50);
            case PUNCH -> end ? inside(x, y, -1000, -450, 300, 200) : inside(x, y, -420, -330, 100, 150);
            case BARRAGE -> inside(x, y, -460, -460, 460, 230);
            case INFERNO -> inside(x, y, -380, -460, 380, 300);
            // 059/060 使用 shootobj 的投射物，083 用发射路径的包络做命中判定。
            case RAPID -> end ? inside(x, y, -600, -232, 130, 128) : inside(x, y, -435, -200, 0, 35);
            case SONIC -> inside(x, y, -500, -250, 120, 50);
            case DIVINE -> inside(x, y, -570, -380, 40, 30);
            case ECLIPSE -> inside(x, y, -700, -600, 700, 200);
            case SPLIT -> inside(x, y, -640, -225, 50, 225);
            case ANGEL -> inside(x, y, -640, -210, 0, 30);
            case ZODIAC -> inside(x, y, -420, -550, 200, -100) || inside(x, y, -645, -395, -35, 50);
            case SALAMANDER -> origin.distanceSq(target) <= 700L * 700;
            case TRIGGER -> phase == VSkillCast.ATTACK ? inside(x, y, -500, -300, -1, 150)
                    : inside(x, y, -650, -450, 650, 350) && origin.distanceSq(target) <= 600L * 600;
            case PRAYER, SHADOW -> false;
        };
    }

    private static boolean inside(int x, int y, int left, int top, int right, int bottom) {
        return x >= left && x <= right && y >= top && y <= bottom;
    }
}
