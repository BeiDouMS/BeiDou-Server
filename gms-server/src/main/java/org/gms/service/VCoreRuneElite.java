package org.gms.service;

import org.gms.server.life.LifeFactory;
import org.gms.server.life.MobSkillFactory;
import org.gms.server.life.MobSkillId;
import org.gms.server.life.MobSkillType;
import org.gms.server.life.Monster;
import org.gms.server.maps.MapleMap;
import org.gms.server.mobvac.MobVacManager;

import java.awt.Point;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntFunction;

/** GameConstants.getEliteInfoByMobLevel 和 Mob.spawnEliteMobRuneOfDarkness。 */
final class VCoreRuneElite {
    private VCoreRuneElite() {}
    private static final int[] HP = {21,29,38,47,60,70,80,100,120,150,150,180,200,240,280,320,360,400,450,500,
            500,500,500,500,500,600,600,600};
    private static final int[] EXP_X2 = {21,29,38,42,46,50,56,62,70,80,76,80,84,88,92,96,100,104,110,114,
            116,120,122,124,126,130,132,134};

    // 282 SkillData 使用按 grade、skill ID 覆盖的映射，仅取可由本服 MobSkillFactory 实际解析的技能。
    private static final int[][] SKILLS = {
            {102, 12, 103, 8, 112, 6, 113, 11, 114, 68, 121, 19, 122, 18, 125, 30, 126, 27, 134, 7, 135, 7, 136, 12, 211, 12, 212, 4},
            {102, 12, 103, 8, 114, 68, 120, 26, 123, 56, 126, 27, 131, 23, 132, 16, 135, 7, 136, 12, 174, 9, 211, 8, 212, 4},
            {112, 6, 113, 11, 114, 68, 120, 26, 121, 19, 122, 18, 123, 56, 126, 27, 132, 16, 133, 23, 172, 8, 174, 9, 211, 12, 212, 4, 213, 1}
    };

    static int grade(int level, int roll) {
        if (level < 210) return Math.max(0, level / 10);
        return level < 220 ? 21 + Math.floorMod(roll, 4) : 25 + Math.floorMod(roll, 3);
    }
    static int hp(long base, int grade) {
        // 非首领精英原有上限，先判断再乘以免高血量模板发生回绕。
        return base > Integer.MAX_VALUE / HP[grade] ? Integer.MAX_VALUE : (int) (base * HP[grade]);
    }
    static int exp(int base, int grade) { return (int)Math.min(Integer.MAX_VALUE, (long)base * EXP_X2[grade] / 2); }

    static void strengthen(Monster elite, int grade) {
        var stats = elite.getStats();
        elite.setStartingHp(hp(elite.getMaxHp(), grade));
        stats.setExp(exp(stats.getExp(), grade));
        if (grade >= SKILLS.length) return;
        var available = new ArrayList<MobSkillId>();
        var table = SKILLS[grade];
        for (int i = 0; i < table.length; i += 2) {
            var type = MobSkillType.from(table[i]).orElse(null);
            if (type != null && MobSkillFactory.getMobSkill(type, table[i + 1]).isPresent())
                available.add(new MobSkillId(type, table[i + 1]));
        }
        var skills = new HashSet<>(stats.getSkills());
        for (int i = 0; i < 2 && !available.isEmpty(); i++) {
            skills.add(available.remove(ThreadLocalRandom.current().nextInt(available.size())));
        }
        stats.setSkills(skills);
    }

    static int spawn(MapleMap map) { return spawn(map, LifeFactory::getMonster); }

    static int spawn(MapleMap map, IntFunction<Monster> factory) {
        if (MobVacManager.isMapVacActive(map)) return 0;
        var mobs = map.getAllMonsters().stream().filter(m -> !m.isFake() && m.isAlive() && !m.isBoss()
                && !m.getStats().isFriendly() && m.getPosition() != null).toList();
        int spawned = 0;
        if (mobs.isEmpty()) return 0;
        var rng = ThreadLocalRandom.current();
        for (int n = 0; n < 3; n++) {
            var sample = mobs.get(rng.nextInt(mobs.size()));
            // 从原始模板重新构造，禁止以本图上一只精英的强化后 HP 再乘倍率。
            var elite = factory.apply(sample.getId());
            if (elite == null || elite.isBoss() || elite.getStats().isFriendly()) continue;
            elite.setElite(true);
            strengthen(elite, grade(elite.getLevel(), rng.nextInt()));
            elite.setFh(sample.getFh());
            elite.setPosition(new Point(sample.getPosition()));
            map.spawnMonster(elite);
            if (elite.getMap() == map) spawned++;
        }
        return spawned;
    }
}
