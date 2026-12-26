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
    TRIGGER(400051073, Job.CORSAIR, 360, 180, 7),
    SPEAR(400011004, Job.DARKKNIGHT, 510, 90, 0),
    SHURIKEN(400041020, Job.NIGHTLORD, 480, 100, 0),
    SPHERE(400031058, Job.WINDARCHER4, 540, 180, 0),
    ORBITAL(400021004, Job.BLAZEWIZARD4, 150, 240, 0),
    BLADES(400041021, Job.BLADE_MASTER, 180, 180, 5),
    COSMOS(400011142, Job.DAWNWARRIOR4, 450, 450, 0),
    ILLUSION(400011124, Job.HERO, 1320, 0, 17),
    NAUTILUS(400051040, Job.CORSAIR, 990, 120, 43),
    TORNADO(400041042, Job.BLADE_MASTER, 420, 120, 0),
    SERPENT(400051015, Job.BUCCANEER, 240, 240, 0),
    BOLT(400031025, Job.MARKSMAN, 0, 100, 0),
    MAHA(400011031, Job.ARAN4, 0, 150, 4),
    ELEMENTAL(400021012, Job.EVAN10, 0, 0, 4),
    CHAIN(400021101, Job.FP_ARCHMAGE, 540, 90, 0),
    CANNON_BALL(400051008, Job.CANNONEER4, 720, 120, 0),
    ICBM(400051024, Job.CANNONEER4, 1000, 0, 1),
    POOL_MAKER(400051074, Job.CANNONEER4, 1320, 360, 20),
    SUPER_CANNON(5341500, Job.CANNONEER4, 120, 0, 120),
    BARREL_MONKEYS(5341502, Job.CANNONEER4, 1500, 0, 28);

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
        if (owner.getJob() != job && !((this == VORTEX || this == ZODIAC || this == ELEMENTAL) && owner.getJob() == Job.EVAN9)) return false;
        var equipped = owner.getInventory(InventoryType.EQUIPPED);
        var weapon = equipped.getItem((short) -11);
        if (weapon == null) return false;
        int type = weapon.getItemId() / 10000;
        return switch (this) {
            case SOUL, FIXED_SOUL, ILLUSION -> type == 130 || type == 131 || type == 140 || type == 141;
            case CROSS -> type == 130 || type == 132 || type == 140 || type == 142;
            case CYCLONE, SPEAR -> type == 143 || type == 144;
            case OMEN, RAPID, SHADOW, SHURIKEN -> type == 147;
            case ECLIPSE, COSMOS -> type == 140 || type == 130;
            case SPHERE -> type == 145;
            case SPLIT, BOLT -> type == 146;
            case MAHA -> type == 144;
            case TEMPEST, BLADES, TORNADO -> {
                var katara = equipped.getItem((short) -10);
                yield type == 133 && katara != null && katara.getItemId() / 10000 == 134;
            }
            case SONIC -> type == 133;
            case PUNCH, SERPENT -> type == 148 || type == 139;
            case BARRAGE, TRIGGER, NAUTILUS -> type == 149;
            case SUPER_CANNON, BARREL_MONKEYS, CANNON_BALL, ICBM, POOL_MAKER -> type == 153;
            case SNOW, VORTEX, DIVINE, INFERNO, PRAYER, ANGEL, ZODIAC, SALAMANDER, ORBITAL, ELEMENTAL, CHAIN -> type == 137 || type == 138;
        };
    }

    boolean magic() {
        return switch (this) {
            case SNOW, VORTEX, DIVINE, INFERNO, PRAYER, ANGEL, ZODIAC, SALAMANDER, ORBITAL, ELEMENTAL, CHAIN -> true;
            default -> false;
        };
    }

    boolean ignoresReflection(boolean finishing) {
        if (this == CHAIN) return finishing;
        if (sequence()) return this != BLADES && (this != TORNADO || finishing);
        return this == TRIGGER || summon() || this == CYCLONE || this == BARRAGE || this == PUNCH && finishing;
    }

    boolean flight() {
        return this == CANNON_BALL || this == BOLT || this == SPEAR || this == SHURIKEN || this == SPHERE || this == ORBITAL || this == TORNADO;
    }

    boolean cannonBurst() {
        return this == SUPER_CANNON || this == BARREL_MONKEYS;
    }

    boolean sequence() {
        return this == ICBM || this == POOL_MAKER || cannonBurst() || flight() || this == CHAIN || this == MAHA || this == ELEMENTAL || this == BLADES || this == COSMOS || this == ILLUSION || this == NAUTILUS || this == SERPENT;
    }

    int primary() {
        return this == ILLUSION ? 400011125 : this == NAUTILUS ? 400051049 : 0;
    }

    int perMobLimit(boolean second) {
        return switch (this) {
            case SPEAR -> 9;
            case ORBITAL, BOLT -> 2;
            case SPHERE -> 15;
            case CANNON_BALL -> 25;
            case BARRAGE -> 20;
            case TORNADO -> second ? 6 : 0;
            default -> 0;
        };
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
        return sequence() && this != SERPENT || summon() || this == PRAYER || this == CROSS || this == CYCLONE || this == SONIC;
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
            case CHAIN -> 400021103;
            case TORNADO -> 400041043;
            case NAUTILUS -> 400051050;
            case SUPER_CANNON, BARREL_MONKEYS -> id + 1;
            case ILLUSION -> 400011126;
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
            case SPEAR -> 1531;
            case SHURIKEN -> 3201;
            case SPHERE -> 23_041;
            case CANNON_BALL -> prepare + VSkillFlight.CANNON_TRAVEL + 1;
            case ICBM, POOL_MAKER -> prepare + (pulseLimit - 1) * interval + 1;
            case ORBITAL -> 2851;
            case BLADES -> 1800;
            case COSMOS -> 15_000;
            case ILLUSION -> 3001;
            case NAUTILUS -> 6921;
            case SUPER_CANNON, BARREL_MONKEYS -> CannonBurst.at(this, pulseLimit - 1) + 1;
            case TORNADO -> 1271;
            case SERPENT -> Integer.MAX_VALUE;
            case BOLT -> 841;
            case CHAIN -> 20_000;
            case MAHA -> 990;
            case ELEMENTAL -> 2071;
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
            case CYCLONE, CROSS, SPEAR, BOLT, ELEMENTAL, BARREL_MONKEYS -> 100;
            default -> 0;
        };
    }

    int ignoreDefense() {
        return switch (this) {
            case CROSS, SONIC, TEMPEST, ZODIAC, TORNADO -> 100;
            case SPLIT -> 25;
            case INFERNO, CYCLONE, SPEAR, ORBITAL, BOLT -> 50;
            case BLADES -> 30;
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
            case BLADES -> inside(x, y, -460, -530, 460, 60);
            case COSMOS -> inside(x, y, -380, -340, 380, 80);
            case ILLUSION -> inside(x, y, -600, -300, 5, 50);
            case SUPER_CANNON, BARREL_MONKEYS -> inside(x, y, -1200, -800, 1200, 800);
            case ICBM -> inside(x, y, -800, -400, -250, 80);
            case POOL_MAKER -> inside(x, y, -800, -450, 450, 300);
            case NAUTILUS -> phase == VSkillCast.STAGE
                    ? inside(x, y, -1100, -350, 50, 150) : inside(x, y, -580, -380, 200, 50);
            case TORNADO -> inside(x, y, -270, -450, 270, 5);
            case SERPENT -> inside(x, y, -275, -145, 275, 55);
            // 飞行中的投射物由 VSkillFlight 在前后两个服务器位置之间扫掠。
            case PRAYER, SHADOW, SPEAR, ORBITAL, SPHERE, SHURIKEN, BOLT, CANNON_BALL -> false;
            case MAHA -> inside(x, y, -480, -550, 450, 190);
            case ELEMENTAL -> inside(x, y, -950, -350, 0, 0);
            case CHAIN -> phase == VSkillCast.STAGE || inside(x, y, -500, -300, 10, 200);
        };
    }

    private static boolean inside(int x, int y, int left, int top, int right, int bottom) {
        return x >= left && x <= right && y >= top && y <= bottom;
    }
}
