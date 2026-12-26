package org.gms.server;

import org.gms.client.status.MonsterStatus;
import org.gms.server.life.Monster;
import org.gms.server.maps.MapleMap;

import java.awt.Point;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 400021101 仅由主攻击实际命中的对象开始。102 控制感染、传播与临时结晶，103 单体引爆。
 * 一次施放独立保存感染对象，不用 083 普通中毒的百分比扣血，也不覆盖其他玩家的状态。
 */
final class VSkillPoison {
    private static final int PERIOD = 1800;
    private static final int RANGE = 330;
    private static final int TOTAL = 17;
    private static final int EACH = 9;

    interface Effects {
        boolean burst(Monster target, int stacks);
        void spread(Point anchor, List<Point> points, boolean crystal);
    }

    private record Infection(Point last, long due, int count) {}
    private record Crystal(Point location, long expire) {}

    private final MapleMap field;
    private final Map<Monster, Infection> infected = new LinkedHashMap<>();
    private final Set<Integer> seen = new HashSet<>();
    private final List<Crystal> crystals = new ArrayList<>();
    private int used;

    VSkillPoison(MapleMap field) {
        this.field = field;
    }

    private boolean present(Monster mob) {
        return mob.isAlive() && mob.getHp() > 0 && field.getMonsterByOid(mob.getObjectId()) == mob
                && mob.getPosition() != null && !mob.isFake() && !mob.getStats().isFriendly();
    }

    void infect(Monster mob, long now) {
        if (mob.getPosition() != null && seen.add(mob.getObjectId())) {
            infected.put(mob, new Infection(new Point(mob.getPosition()), now + PERIOD, 0));
        }
    }

    private boolean spread(Point anchor, long now, boolean crystal, Effects effects) {
        var near = field.getMonsters().stream().filter(Monster.class::isInstance).map(Monster.class::cast)
                .filter(mob -> !seen.contains(mob.getObjectId()) && present(mob)
                        && !mob.isBuffed(MonsterStatus.MAGIC_IMMUNITY)
                        && anchor.distanceSq(mob.getPosition()) <= RANGE * RANGE)
                .sorted(Comparator.comparingDouble((Monster mob) -> anchor.distanceSq(mob.getPosition()))
                        .thenComparingInt(Monster::getObjectId))
                .limit(crystal ? 1 : 3).toList();
        if (!near.isEmpty()) {
            var points = new ArrayList<Point>();
            for (var target : near) {
                infect(target, now);
                points.add(new Point(target.getPosition()));
            }
            effects.spread(anchor, points, crystal);
            return true;
        }
        if (!crystal && crystals.size() < 3) {
            crystals.add(new Crystal(new Point(anchor), now + 5000));
            effects.spread(anchor, List.of(), true);
        }
        return false;
    }

    /** 仅遍历进入本轮前已感染的怪，避免同一轮传染立即递归引爆。 */
    boolean update(long now, Effects effects) {
        for (var it = crystals.iterator(); it.hasNext();) {
            var crystal = it.next();
            if (now >= crystal.expire() || spread(crystal.location(), now, true, effects)) it.remove();
        }
        for (Monster mob : List.copyOf(infected.keySet())) {
            var state = infected.get(mob);
            if (!present(mob)) {
                infected.remove(mob);
                spread(state.last(), now, false, effects);
                continue;
            }
            Point current = new Point(mob.getPosition());
            if (now < state.due()) {
                if (!current.equals(state.last())) infected.put(mob, new Infection(current, state.due(), state.count()));
                continue;
            }
            int count = state.count();
            if (effects.burst(mob, Math.min(5, count))) {
                count++;
                if (++used == TOTAL) {
                    // 17 次共享预算消耗完毕，只在最后一个有效对象上追加一次收尾。
                    if (count < EACH && present(mob)) effects.burst(mob, Math.min(5, count));
                    infected.clear();
                    crystals.clear();
                    return false;
                }
                spread(current, now, false, effects);
            }
            if (count >= EACH || !present(mob)) infected.remove(mob);
            else infected.put(mob, new Infection(current, now + PERIOD, count));
        }
        return !infected.isEmpty() || !crystals.isEmpty();
    }
}
