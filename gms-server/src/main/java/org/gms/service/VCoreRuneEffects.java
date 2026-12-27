package org.gms.service;

import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.client.SkillFactory;
import org.gms.client.status.MonsterStatus;
import org.gms.server.TimerManager;
import org.gms.server.life.Monster;
import org.gms.server.maps.MapleMap;
import org.gms.util.PacketCreator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Point;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;

/** 282 持续轮效由服务端计时和选怪。083 客户端不提交轮效伤害或目标。 */
final class VCoreRuneEffects {
    private static final Logger log = LoggerFactory.getLogger(VCoreRuneEffects.class);
    private VCoreRuneEffects() {}
    private static final int[] SKILLS = {0,80001762,80001757,0,80001878,80002888,80002889,80002890,80003912};
    private static final int[] TIME = {0,45,45,0,180,30,30,45,30};
    static int duration(int type) { return TIME[type] * 1000; }

    private static boolean loaded(int id, long duration) {
        var skill = SkillFactory.getSkill(id);
        if (skill == null || skill.getId() != id || skill.getMaxLevel() < 1) return false;
        var effect = skill.getEffect(1);
        return effect != null && (duration == 0 || effect.getDuration() == duration);
    }

    static boolean ready(int type) {
        if (type < 0 || type >= TIME.length || !loaded(type == 8 ? 80003910 : VCoreRune.SKILL, VCoreRune.BUFF))
            return false;
        if (type == 1) return loaded(80001756, duration(type)) && loaded(SKILLS[type], 0);
        return SKILLS[type] == 0 || loaded(SKILLS[type], duration(type));
    }

    static int choose() {
        int[] candidates = new int[9];
        int count = 0;
        for (int type = 0; type < candidates.length; type++) if (ready(type)) candidates[count++] = type;
        return count == 0 ? -1 : candidates[ThreadLocalRandom.current().nextInt(count)];
    }

    record Attack(int damage, int lines, int targets, int delay, int interval, int left, int top, int right, int bottom) {
        boolean contains(Point origin, Point point) {
            int dx = point.x - origin.x, dy = point.y - origin.y;
            return dx >= left && dx <= right && dy >= top && dy <= bottom;
        }
    }

    static Attack attack(int type) {
        return switch (type) {
            // 282 雷轮由客户端执行随机区域请求。083 以 common.x 代替缺失的普通 damage，不取 PVPcommon。
            case 1 -> new Attack(5000, 1, 15, 0, 4000, -300, -704, 300, 0);
            case 5 -> new Attack(100, 1, 10, 2000, 2000, -500, -500, 500, 500);
            case 6 -> new Attack(1000, 3, 15, 4000, 4000, -750, -600, 750, 300);
            case 7 -> new Attack(1250, 5, 8, 120, 2000, -300, -300, 300, 300);
            case 8 -> new Attack(1000, 1, 15, 2000, 1000, -700, -950, 700, 450);
            default -> null;
        };
    }

    private record Pulse(Character owner, MapleMap map, int type, Point origin, Attack attack, long until, AtomicLong next) {}
    private static final Map<Integer, Pulse> RUNNING = new ConcurrentHashMap<>();

    static void leave(Character chr) {
        Pulse current = RUNNING.get(chr.getId());
        if (current != null && current.owner == chr) RUNNING.remove(chr.getId(), current);
    }

    static void activate(Character chr, MapleMap map, int type, Point position) {
        leave(chr);
        if (chr.getMap() != map || !chr.isAlive()) return;
        try {
            if (type == 3) {
                VCoreRuneElite.spawn(map);
                return;
            }
            Attack attack = attack(type);
            if (attack == null) return;  // 巨人缩放和移动由地图同步，技能轮在 addCooldown 限时。
            var pulse = new Pulse(chr, map, type, new Point(position), attack,
                    System.currentTimeMillis() + duration(type), new AtomicLong());
            RUNNING.put(chr.getId(), pulse);
            TimerManager.getInstance().schedule(() -> RUNNING.remove(chr.getId(), pulse), duration(type));
            if (type != 7) later(pulse, attack.delay);
        } catch (RuntimeException e) {
            log.warn("[符文] 角色 {} 的轮效 {} 启动失败", chr.getId(), type, e);
        }
    }

    private static boolean valid(Pulse pulse) {
        Character c = pulse.owner;
        return RUNNING.get(c.getId()) == pulse && System.currentTimeMillis() < pulse.until
                && c.getMap() == pulse.map && c.isAlive() && c.isLoggedInWorld()
                && pulse.map.getCharacterById(c.getId()) == c;
    }

    private static void later(Pulse p, int delay) {
        TimerManager.getInstance().schedule(() -> {
            if (!valid(p)) return;
            try {
                strike(p, p.origin);
                if (valid(p) && System.currentTimeMillis() + p.attack.interval < p.until) later(p, p.attack.interval);
            } catch (RuntimeException ex) {
                RUNNING.remove(p.owner.getId(), p);
                log.warn("[符文] 角色 {} 的轮效 {} 中止", p.owner.getId(), p.type, ex);
            }
        }, delay);
    }

    /** 仅已结算攻击触发，轮效自身的地图伤害不经过此入口。 */
    static void onAttack(Character chr, Map<Integer, Integer> hits) {
        var p = RUNNING.get(chr.getId());
        if (p == null || p.type != 7 || !valid(p) || hits == null || hits.isEmpty()) return;
        long now = System.currentTimeMillis(), expected = p.next.get();
        if (expected > now) return;
        for (var hit : hits.entrySet()) {
            if (hit.getKey() == null || hit.getValue() == null || hit.getValue() <= 0) continue;
            var target = p.map.getMonsterByOid(hit.getKey());
            if (target != null && (target.isFake() || target.getStats().isFriendly())) continue;
            // 本次实伤若已击杀首个目标，改从施放者周围查找可转移单位。
            var pos = target == null ? chr.getPosition() : target.getPosition();
            if (pos == null) continue;
            Point center = new Point(pos);
            if (!p.next.compareAndSet(expected, now + p.attack.interval)) return;
            transfer(p, center, new HashSet<>(), true);
            return;
        }
    }

    private static List<Monster> enemies(MapleMap field) {
        return field.getAllMonsters().stream()
                .filter(m -> m.isAlive() && !m.isBoss() && !m.isFake() && !m.getStats().isFriendly() && m.getPosition() != null)
                .toList();
    }

    // 转移轮以 120 ms 为间隔，从上一击的位置继续寻找未命中的邻近单位。
    private static void transfer(Pulse pulse, Point center, Set<Integer> visited, boolean show) {
        TimerManager.getInstance().schedule(() -> {
            if (!valid(pulse)) return;
            var next = enemies(pulse.map).stream()
                    .filter(m -> !visited.contains(m.getObjectId()) && pulse.attack.contains(center, m.getPosition()))
                    .min(Comparator.comparingDouble(m -> center.distanceSq(m.getPosition()))).orElse(null);
            if (next == null) return;
            visited.add(next.getObjectId());
            Point pos = new Point(next.getPosition());
            boolean landed = hit(pulse, List.of(next), show);
            if (visited.size() < pulse.attack.targets && valid(pulse))
                transfer(pulse, pos, visited, show && !landed);
        }, pulse.attack.delay);
    }

    // 光束由角色向范围内的敌人延展，按 common.range 及 lt2/rb2 的 100 像素半宽裁剪。
    static boolean beam(Point player, Point end, Point target) {
        double dx = end.x - player.x, dy = end.y - player.y;
        double distance = dx * dx + dy * dy;
        if (distance > 1100d * 1100) return false;
        double t = distance == 0 ? 0 : ((target.x - player.x) * dx + (target.y - player.y) * dy) / distance;
        t = Math.max(0, Math.min(1, t));
        return target.distanceSq(player.x + dx * t, player.y + dy * t) <= 100d * 100;
    }

    static List<Monster> targets(int type, Point origin, List<Monster> enemies) {
        Attack a = attack(type);
        if (a == null || enemies.isEmpty() || origin == null) return List.of();
        if (type == 1) return lightning(enemies, a).stream().flatMap(List::stream).toList();
        var nearby = enemies.stream().filter(m -> a.contains(origin, m.getPosition()))
                .sorted(Comparator.comparingDouble(m -> origin.distanceSq(m.getPosition()))).toList();
        if (type != 6 || nearby.isEmpty()) return nearby.stream().limit(a.targets).toList();
        Point far = nearby.getLast().getPosition();
        return nearby.stream().filter(m -> beam(origin, far, m.getPosition())).limit(a.targets).toList();
    }

    // 80001756.x / 80001762.v 均为 3。按落点分组，每只怪最多选中一次，全波至多 15 只。
    private static List<List<Monster>> lightning(List<Monster> enemies, Attack attack) {
        var centers = new ArrayList<>(enemies.stream().map(m -> new Point(m.getPosition())).distinct().toList());
        Collections.shuffle(centers, ThreadLocalRandom.current());
        var drops = centers.subList(0, Math.min(3, centers.size()));
        var groups = new ArrayList<List<Monster>>();
        for (int i = 0; i < drops.size(); i++) groups.add(new ArrayList<>());
        int count = 0;
        for (Monster mob : enemies) {
            Point pos = mob.getPosition();
            int index = -1;
            for (int i = 0; i < drops.size(); i++) {
                Point center = drops.get(i);
                if (attack.contains(center, pos) && (index < 0 || center.distanceSq(pos) < drops.get(index).distanceSq(pos)))
                    index = i;
            }
            if (index < 0) continue;
            groups.get(index).add(mob);
            if (++count == attack.targets) break;
        }
        for (int i = 0; i < drops.size(); i++) {
            Point center = drops.get(i);
            groups.get(i).sort(Comparator.comparingDouble(m -> center.distanceSq(m.getPosition())));
        }
        return groups;
    }

    private static void strike(Pulse pulse, Point center) {
        var enemies = enemies(pulse.map);
        if (pulse.type == 1) {
            for (var group : lightning(enemies, pulse.attack)) hit(pulse, group, true);
            return;
        }
        var origin = pulse.type == 6 ? pulse.owner.getPosition() : center;
        hit(pulse, targets(pulse.type, origin, enemies), true);
    }

    // 实际扣血才发命中位置，每个落点或每轮技能只发一次，不随段数、目标数量增长。
    private static boolean hit(Pulse pulse, List<Monster> targets, boolean show) {
        if (targets.isEmpty()) return false;
        boolean landed = false;
        var owner = pulse.owner;
        var field = pulse.map;
        var attack = pulse.attack;
        boolean magic = owner.getJobStyle() == Job.MAGICIAN;
        int base = magic ? owner.calculateMaxBaseMagicDamage(owner.getTotalMagic()) : owner.calculateMaxBaseDamage(owner.getTotalWatk());
        for (Monster mob : targets) {
            if (mob.isBuffed(magic ? MonsterStatus.MAGIC_IMMUNITY : MonsterStatus.WEAPON_IMMUNITY)
                    || mob.isBuffed(magic ? MonsterStatus.MAGIC_REFLECT : MonsterStatus.WEAPON_REFLECT)) continue;
            int defense = magic ? mob.getStats().getMDDamage() : mob.getStats().getPDDamage();
            long damage = Math.max(1L, (long)base * attack.damage / 100 - Math.max(0, defense));
            for (int i = 0; i < attack.lines; i++) {
                if (!valid(pulse)) return landed;
                if (!mob.isAlive() || field.getMonsterByOid(mob.getObjectId()) != mob) break;
                Point pos = !landed && show ? new Point(mob.getPosition()) : null;
                if (!field.damageMonster(owner, mob, damage)) continue;
                if (pos != null && pos.x == (short) pos.x && pos.y == (short) pos.y)
                    field.broadcastMessage(VCoreRunePacket.hit(field.getId(), owner.getId(), pulse.type, pos.x, pos.y));
                landed = true;
                field.broadcastMessage(PacketCreator.damageMonster(mob.getObjectId(), damage, owner.getDamageSkin()));
            }
        }
        return landed;
    }
}
