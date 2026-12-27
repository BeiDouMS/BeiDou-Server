package org.gms.server;

import org.gms.client.SkillFactory;
import org.gms.client.ZeroTimeForce;
import org.gms.constants.skills.Bowmaster;
import org.gms.constants.skills.NightWalker;
import org.gms.server.life.Element;
import org.gms.server.life.Monster;
import org.gms.server.maps.FieldLimit;
import org.gms.util.Randomizer;

import java.awt.Point;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;

import static org.gms.server.VSkillRule.*;

/** 对照 282 common / extraSkillInfo / multiAttackInfo，区分按下、再次按下、持续和命中触发。 */
final class VSkillSeries extends VSkillArea {
    private record Curse(Monster monster, long until, int layers) {}
    private final Map<Integer, Curse> curses = new HashMap<>();
    private long arrowsUntil;
    private long fireReady;
    private int orbs;
    boolean passive;

    VSkillSeries(VSkillExpansion.Session session, VSkillRule source, int level, StatEffect effect, int trigger) {
        super(session, source, level, effect, trigger);
    }

    boolean prepare() {
        switch (rule) {
            case ASSAULT, DASH -> {
                destination = landing(rule == ASSAULT ? 600 : 540);
                if (destination == null) return false;
            }
            case ADRENALINE -> {
                int state = session.adrenalineSource();
                if (state == 0) return false;
                if (state == 21120003) rule = AWAKENING;
            }
            case BEHOLDER -> anchor = ahead(anchor, 180, 0);
            case IFRIT -> {
                var summon = owner.getSummonByKey(2121005);
                if (summon == null || summon.getPosition() == null) return false;
                anchor = new Point(summon.getPosition());
                end += Math.min(5, burns()) * 600L;
            }
            case PEACEMAKER -> anchor = ahead(anchor, 75, -65);
            case SHARK -> anchor = ahead(anchor, 180, -95);
            case EVISCERATE -> {
                if (gauge.wounds >= 3 && gauge.woundDeadline > now()) {
                    var enemy = map.getMonsterByOid(gauge.wounded);
                    if (present(enemy) && here().distanceSq(enemy.getPosition()) <= 1300L * 1300
                            && !FieldLimit.MOVEMENTSKILLS.check(map.getFieldLimit())) {
                        Point behind = ahead(enemy.getPosition(), 45, -30);
                        var ground = map.getPointBelow(behind);
                        if (ground != null && ground.distanceSq(behind) < 70L * 70) {
                            focus = enemy;
                            destination = ground;
                            fixed = true;
                        }
                    }
                }
            }
            case JUPITER -> anchor = ahead(anchor, 0, -30);
            default -> { }
        }
        return true;
    }

    long cooldown() {
        return switch (source) {
            case THOR -> 2500;
            case DASH -> 500;
            case GALE -> 300;
            case SILHOUETTE -> 1500;
            case EVISCERATE -> fixed ? 20000 : 14000;
            default -> effect.getCooldown() * 1000L;
        };
    }

    void open() {
        send(0, anchor, List.of());
        switch (rule) {
            case ADRENALINE, AWAKENING -> {
                // Twelve distinct waves. A late tick may drain due waves while the cast
                // is valid, but must not skip an index or extend the six-second window.
                int power = rule == AWAKENING ? 650 + 26 * level : 600 + 24 * level;
                for (int wave = 0; wave < 12; wave++) {
                    at(start + wave * 500L, () -> strike(1, anchor, power, 14, 12, rect(anchor, -550, -450, 550, 250)));
                }
            }
            case TIGER -> strike(1, anchor, damage(), lines(), targets(), 100, 50,
                    rect(anchor, -495, -335, 70, 80));
            case LIMIT, JOIN, FLASH, WEAPON -> openZero();
            case INSTINCT -> bonus = 3 + level / 3;
            case UNITY -> {
                bonus = 60 + level / 2;
                unity = new VSkillUnity(owner, map, session.clock, end);
                refreshUnity();
                series(500, 500, (int) ((end - start) / 500), i -> refreshUnity());
            }
            case THOR -> thor();
            case BEHOLDER -> series(180, 180, 16, i -> {
                if (!session.summoned(1321007)) stop();
                else strike(1, anchor, damage(), lines(), targets(), 0, 20, rect(anchor, -320, -260, 180, 80));
            });
            case DARK_AURA -> {
                series(1500, 1500, 26, i -> auraPulse());
                series(10000, 10000, 3, i -> shield = owner.getCurrentMaxHp() * (15 + level / 2) / 100);
            }
            case PUNISHER, WIND_SPIRIT -> homing();
            case NOVA -> nova();
            case IFRIT -> series(600, 600, 10, i -> {
                var summon = owner.getSummonByKey(2121005);
                if (summon == null || !session.summoned(2121005)) stop();
                else attack(1, new Point(summon.getPosition()), -480, -360, 480, 90);
            });
            case THUNDER_BREAK -> lightningWall();
            case JUPITER -> jupiter();
            case PEACEMAKER -> peace();
            case RAIN -> bonus = 15 + level / 2;
            case AFTERIMAGE -> {
                arrowsUntil = start + 3000;
                at(start, this::activeAfterimage);
            }
            case QUIVER -> bonus = 15;
            case SILHOUETTE -> { }
            case TRUE_SNIPE -> session.gauge.protectedUntil = now() + 3000;
            case ASSAULT -> rush();
            case EVISCERATE -> eviscerate();
            case FORMATION -> formation();
            case PHANTOM -> phantom();
            case LORD -> {
                bonus = 20 + level / 5;
                gauge.protectedUntil = now() + 1000;
            }
            case DASH -> {
                int distance = dashReach(map.getFootholds(), anchor, destination);
                var area = rect(anchor, -distance, -165, 5, 65);
                strike(1, anchor, damage() * 130 / 100, lines(), targets(), area.and(Monster::isBoss));
                int rest = targets() - landed.size();
                if (rest > 0) strike(1, anchor, damage(), lines(), rest, area.and(m -> !m.isBoss()));
                if (valid()) move(destination);
            }
            case DEAD_EYE -> {
                series(0, 480, 8, i -> {
                    if (fixed) return;
                    var locked = nearby(anchor, 720, targets(), rect(anchor, -600, -350, 600, 200));
                    for (var target : locked) stacks.merge(target.getObjectId(), 1, Integer::sum);
                    if (!locked.isEmpty()) send(6, anchor, locked.stream().map(Monster::getPosition).toList());
                });
                after(3370, this::fireEye);
            }
            case FLARE -> {
                // 282 extraSkillInfo：旭日 400011048 延迟 810 ms，沉月 400011049 立即命中。
                // XY 的阶段 6 选用月形素材。两种姿态共用一次触发和冷却。
                if (trigger == VSkillStance.MOON) attack(6, anchor, -550, -375, 450, 250);
                else at(start + 810, () -> attack(1, anchor, -550, -375, 450, 250));
            }
            case FLAME -> flame();
            case GALE -> gale();
            case WIND_WALL -> shield = 300;
            case SHADOW_BITE -> {
                var box = rect(anchor, -450, -450, 450, 150);
                strike(6, anchor, 1233 + 48 * level, lines(), targets(), box.and(Monster::isBoss));
                int rest = targets() - landed.size();
                var bitten = new ArrayList<>(landed);
                var spear = session.active.get(SPEAR);
                if (spear != null) landed.forEach(spear::shadowSpear);
                if (rest > 0) {
                    strike(1, anchor, damage(), lines(), rest, box.and(m -> !m.isBoss()));
                    bitten.addAll(landed);
                    if (spear != null) landed.forEach(spear::shadowSpear);
                }
                if (valid()) session.bats.bite(bitten);
            }
            case LIGHTNING -> bonus = 12 + level / 2;
            case SHARK -> shark();
            case LIGHTNING_SPEAR -> {
                attack(1, anchor, -430, -475, 130, 50);
                for (int delay : new int[]{1350,1530,1710,1980}) {
                    after(delay, () -> strike(6, anchor, 200 + 8 * level, 7, 8, rect(anchor, -430, -475, 130, 50)));
                }
            }
            case BOLT_COMBO -> boltCombo();
            case BLIZZARD -> {
                owner.setCombo((short) Math.min(Short.MAX_VALUE, owner.getCombo() + 200));
                curse(true);
                series(1000, 1000, 19, i -> curse(false));
            }
            case BREAK -> dragon();
            case ICE_AGE, MAGAZINE, SPREAD, THROWING_TALISMAN, ELYSION, SPEAR, SERVANT -> { }
            default -> throw new IllegalStateException(rule.name());
        }
        session.updateBonus();
        arm();
    }

    void repeat(Point aim) {
        if (!valid() || now() < ready) return;
        switch (rule) {
            case FLASH -> flashReturn();
            case DARK_AURA -> darkSlashes();
            case THUNDER_BREAK -> fixed = true;
            case PEACEMAKER -> peaceFinish();
            case SILHOUETTE, BLIZZARD -> stop();
            case BREAK, BREATH -> transform(RECALL);
            case GALE -> {
                ready = now() + 300;
                anchor = here();
                send(0, anchor, List.of());
            }
            case ASSAULT -> {
                if (count >= 4 || FieldLimit.MOVEMENTSKILLS.check(map.getFieldLimit())) return;
                left = owner.isFacingLeft();
                destination = landing(600);
                if (destination != null && effect.canPayVSkillCost(owner) && effect.applyTo(owner)) rush();
            }
            case TRUE_SNIPE -> {
                if (aim == null || now() >= start + 2000 || fixed
                        || Math.abs(aim.x - anchor.x) > 700 || Math.abs(aim.y - anchor.y) > 400) return;
                fixed = true;
                Point crosshair = new Point(aim);
                series(0, 90, 6, i -> strike(1, crosshair, damage() * 2, 14, 12, 100, 100,
                        rect(crosshair, -155, -155, 155, 155)));
            }
            case MAGAZINE -> {
                long pressed = now();
                boolean facing = owner.isFacingLeft();
                if (count >= 8 || end - pressed <= 270 || owner.getMp() < 150
                        || !owner.applyHpMpChange(0, 0, -150)) return;
                count++;
                ready = pressed + 420;
                volley(pressed, facing, 4, 90, i -> {
                    Point point = here();
                    var list = nearby(point, 811, 1, rect(point, -780, -190, 10, 100));
                    if (list.isEmpty()) return;
                    Monster monster = list.getFirst();
                    if (strike(1, point, 500 + 20 * level, 9, 1, 100, 25, m -> m == monster)) {
                        VSkillCast.ownerAttacked(owner, 400031056, Map.of(monster.getObjectId(), 9));
                    }
                });
            }
            case LORD -> {
                if (orbs >= 3) return;
                orbs++;
                ready = now() + 420;
                var from = here();
                series(0, 120, 14, i -> {
                    Point point = ahead(from, 55 * i, 0);
                    strike(1, point, damage(), 10, 10, 50, 50, rect(point, -230, -210, 230, 90));
                });
            }
            case DEAD_EYE -> fireEye();
            case ELYSION -> elysion();
            case BOLT_COMBO -> boltCombo();
            default -> { }
        }
    }

    static int dashReach(org.gms.server.maps.FootholdTree tree, Point from, Point to) {
        int distance = Math.abs(to.x - from.x);
        if (distance != 540) return distance;
        Point edge = new Point(to.x + (to.x < from.x ? -10 : 10), to.y);
        return crossesWall(tree, to, edge) ? distance : 550;
    }

    private void rush() {
        count++;
        Point center = here();
        ready = now() + 270;
        strike(1, center, damage(), lines(), targets(), 25, 100, rect(center, -Math.abs(destination.x - center.x), -150, 50, 50));
        if (valid()) move(destination);
    }

    private void eviscerate() {
        if (!fixed) {
            after(570, () -> strike(1, anchor, 675 + 27 * level, 5, 10, rect(anchor, -500, -300, 100, 80)));
            return;
        }
        gauge.wounds = 0;
        gauge.protectedUntil = now() + 1800;
        move(destination);
        series(0, 90, 5, i -> strike(6, destination, 825 + 33 * level, 7, 1, 100, 100, monster -> monster == focus));
    }

    private void formation() {
        int[] times = {0, 900, 1680, 2340, 2820, 3180, 3420, 3600, 3720};
        int[][] ranges = {{-375, -335, 375, 70}, {-325, -400, 325, 130}, {-400, -180, 400, 60}, {-170, -560, 170, 90}};
        for (int i = 0; i < times.length; i++) {
            int stage = i == 0 ? 0 : (i - 1) % 3 + 1;
            int[] r = ranges[stage];
            after(times[i], () -> strike(stage <= 1 ? 1 : stage + 4, anchor, damage(), lines(), targets(),
                    0, 100, rect(anchor, r[0], r[1], r[2], r[3])));
        }
        series(4170 + 900, 30, 8, i -> strike(8, anchor, 790 + 30 * level, 15, 8,
                0, 100, rect(anchor, -500, -550, 500, 100)));
    }

    private void phantom() {
        if (trigger == 4341009) {
            series(30, 90, 5, i -> strike(7, anchor, 435 + 17 * level, 4, 2, 0, 30,
                    rect(anchor, -430, -205, 20, 80)));
        } else {
            strike(1, anchor, 475 + 19 * level, 6, 8, 0, 30, rect(anchor, -300, -300, 300, 80));
            series(180, 90, 6, i -> {
                Monster enemy = nearest(anchor, 550);
                if (enemy == null) return;
                boolean same = !visited.add(enemy.getObjectId());
                strike(6, anchor, (500 + 20 * level) / (same ? 2 : 1), 3, 1, 0, 30, m -> m == enemy);
            });
        }
    }

    private void openZero() {
        boolean beta = ZeroTimeForce.isBeta(owner);
        switch (rule) {
            case LIMIT -> {
                attack(1, anchor, -750, -500, 750, 500);
                bonus = 30 + level / 5;
                series((int) (end - start - 600), 90, 6, i -> {
                    Point point = here();
                    strike(6, point, 375 + 15 * level, 12, 15, rect(point, -750, -500, 750, 500));
                });
            }
            case JOIN -> {
                gauge.protectedUntil = end;
                int[] times = {0, 540, 990, 1440, 2160, 2520};
                int[] powers = {1000 + 40 * level, 950 + 38 * level, 1200 + 48 * level};
                int[] lines = {8, 12, 13};
                for (int i = 0; i < times.length; i++) {
                    int index = i;
                    after(times[i], () -> strike(index % 2 == 0 ? 1 : 6, anchor, powers[index / 2],
                            lines[index / 2], 12, rect(anchor, -550, -450, 550, 250)));
                }
                series(3000, 120, 3, i -> strike(7, anchor, 1100 + 44 * level, 15, 12, 0, 100,
                        rect(anchor, -550, -450, 550, 250)));
            }
            case FLASH -> {
                ready = now() + 300;
                strike(beta ? 1 : 6, anchor, beta ? 840 + 34 * level : damage(), beta ? 5 : 6, 8,
                        rect(anchor, -285, -365, 285, 100));
            }
            case WEAPON -> {
                int swords = beta ? 3 : 9;
                series(120, 120, swords, i -> {
                    if (beta) {
                        var area = rect(anchor, -550, -450, 550, 250);
                        strike(1, anchor, damage(), 9, 4, area);
                        after(120, () -> strike(1, anchor, damage(), 9, 4, area));
                    } else {
                        Monster target = nearest(anchor, 550);
                        if (target != null) strike(6, new Point(target.getPosition()), damage(), 6, 1, m -> m == target);
                    }
                });
            }
            default -> throw new IllegalStateException(rule.name());
        }
    }

    private void flashReturn() {
        if (fixed || FieldLimit.MOVEMENTSKILLS.check(map.getFieldLimit())
                || !ZeroTimeForce.spendFlashReturn(owner)) return;
        fixed = true;
        boolean beta = ZeroTimeForce.isBeta(owner);
        end = now() + 600;
        move(anchor);
        series(0, 120, 3, i -> strike(beta ? 7 : 8, anchor, beta ? 770 + 30 * level : 545 + 20 * level,
                beta ? 12 : 15, 15, rect(anchor, -550, -450, 550, 250)));
    }

    private void fireEye() {
        if (fixed) return;
        fixed = true;
        end = now() + 1200;
        int index = 0;
        for (var target : nearby(anchor, 720, targets(), rect(anchor, -600, -350, 600, 200))) {
            int accuracy = Math.min(8, stacks.getOrDefault(target.getObjectId(), 0));
            int power = damage() + (904 + 38 * level - damage()) * accuracy / 8;
            after(index++ * 90, () -> strike(1, anchor, power, 15, 1, 100, 0, m -> m == target));
        }
    }

    private void flame() {
        boolean fox = session.summoned(12111004);
        if (strength > 0) fox = !fox;
        if (fox) {
            series(0, 400, 11, i -> {
                for (var target : nearby(here(), 650, 8, m -> true)) {
                    strike(7, new Point(target.getPosition()), 500 + 20 * level, 1, 1, m -> m == target);
                }
            });
        } else {
            strike(1, anchor, damage(), 12, 15, rect(anchor, -500, -380, 500, 80));
            series(1000, 1000, 17, i -> {
                var list = nearby(anchor, 500, 5, m -> stacks.getOrDefault(m.getObjectId(), 0) < 5);
                for (var target : list) {
                    var area = rect(new Point(target.getPosition()), -120, -120, 120, 120);
                    strike(6, target.getPosition(), 500 + 20 * level, 5, 3,
                            area.and(m -> stacks.getOrDefault(m.getObjectId(), 0) < 5));
                    for (var enemy : landed) stacks.merge(enemy.getObjectId(), 1, Integer::sum);
                }
            });
        }
    }

    private void boltCombo() {
        if (count >= 12) return;
        boolean last = ++count == 12;
        ready = now() + (last ? 510 : 180);
        Point center = here();
        if (strike(last ? 7 : 1, center, last ? 910 + 36 * level : damage(), last ? 7 : 5,
                last ? 7 : 4, rect(center, -650, -400, 450, 300))) {
            session.thunder(now());
            var marks = List.copyOf(landed);
            series(last ? 510 : 330, 180, 3, i -> {
                var target = marks.get(i % marks.size());
                if (!present(target)) return;
                Point point = new Point(target.getPosition());
                strike(last ? 8 : 6, point, last ? 975 + 39 * level : 715 + 28 * level, last ? 6 : 4,
                        last ? 8 : 3, rect(point, -250, -30, 250, 30));
            });
        }
    }

    // 282 的 400011122.skillList。普通攻击、超摆和冰块自身不在名单中。
    static boolean blizzardSource(int id) {
        return switch (id) {
            case 21001010, 21000006, 21000007, 21001012, 21001013, 21101004, 21111032, 21111033,
                    21111017, 21121022, 21121016, 21121017, 21121030, 21121006, 21121054, 21121055,
                    21121056, 400011031, 400010070, 21141000, 21141001, 21141002, 21141003, 21141008,
                    21141500, 21141502, 21141009, 21141010, 21141011 -> true;
            default -> false;
        };
    }

    private void curse(boolean opening) {
        long at = now();
        Point origin = here();
        var area = opening ? rect(origin, -500, -400, 500, 250) : rect(origin, -550, -350, 550, 200);
        // 光环再次选中到期目标时重新施加，已有有效标记只由真正的命中延长。
        curses.values().removeIf(c -> c.until() <= at || !present(c.monster()));
        var marked = map.getMonsters().stream().filter(Monster.class::isInstance).map(Monster.class::cast)
                .filter(this::present).filter(area)
                .sorted(Comparator.comparingLong(Monster::getMaxHp).reversed()
                        .thenComparingDouble(m -> origin.distanceSq(m.getPosition())).thenComparingInt(Monster::getObjectId))
                .limit(opening ? 10 : 5).toList();
        for (var target : marked) {
            curses.putIfAbsent(target.getObjectId(), new Curse(target, Math.min(end, at + 15000), 0));
        }
        if (!marked.isEmpty()) send(6, origin, marked.stream().map(Monster::getPosition).toList());
    }

    private void iceBlock(int skill, Map<Integer, Integer> hits) {
        if (!blizzardSource(skill)) return;
        long at = now();
        Curse best = null;
        for (var hit : hits.entrySet()) {
            if (hit.getValue() <= 0) continue;
            Curse curse = curses.get(hit.getKey());
            if (curse == null || curse.until() <= at || !present(curse.monster())) continue;
            if (best == null || curse.monster().getMaxHp() > best.monster().getMaxHp()) best = curse;
        }
        if (best == null) return;
        // 只选实际受击且仍带标记的同一怪物实例。整次命中共享 400ms 冰块冷却。
        var target = best.monster();
        var center = new Point(target.getPosition());
        int layers = Math.min(6, best.layers() + 1);
        fireReady = at + 400;
        curses.put(target.getObjectId(), new Curse(target, Math.min(end, at + 20000), layers));
        strike(1, center, 640 + level * 25, 4 + layers, 15, rect(center, -750, -750, 750, 400));
    }

    private void elysion() {
        if (count >= 30 || now() < ready) return;
        ready = now() + 450;
        count++;
        Point center = here();
        series(0, 90, 5, i -> strike(1, center, 330 + 14 * level, 5, 15, 0, 20,
                rect(center, -550, -300, 350, 120)));
        if (count % 3 == 0) {
            series(540, 90, 5, i -> strike(6, center, damage(), lines(), targets(),
                    rect(center, -400, -290, 400, 100)));
        }
    }

    int incoming(int incoming) {
        if (incoming <= 0) return 0;
        int maximum = Math.max(1, owner.getCurrentMaxHp());
        switch (rule) {
            case DARK_AURA -> {
                int reduced = (int) (incoming * (96L - level / 5) / 100);
                int absorbed = Math.min(shield, reduced);
                shield -= absorbed;
                return reduced - absorbed;
            }
            case WIND_WALL -> {
                int cost = (int) Math.min(301, Math.ceilDiv(incoming * 100L, maximum));
                if (shield >= cost) {
                    shield -= cost;
                    if (shield == 0) stop();
                    return 0;
                }
                stop();
            }
            case SILHOUETTE -> {
                if ((incoming * 2L >= maximum || incoming >= owner.getHp()) && gauge.charges(rule, now()) > 0) {
                    gauge.spend(rule, 1, now());
                    send(6, here(), List.of());
                    return Math.max(1, (int) (incoming * (70L - 2 * level) / 100));
                }
            }
            default -> { }
        }
        return incoming;
    }

    // 增益开启和实际出手可以相隔几十秒。每轮独立保存方向，迟到的上一轮仍使用原来的朝向。
    private void volley(long pressed, boolean facing, int shots, int interval, IntConsumer fire) {
        for (int i = 0; i < shots; i++) {
            int index = i;
            at(pressed + (long) index * interval, () -> {
                left = facing;
                fire.accept(index);
            });
        }
    }

    private void refreshUnity() {
        Point point = unity.refresh();
        if (point != null) send(6, here(), List.of(point));
    }

    void direct(int skill, Monster target, Map<Integer, Integer> hits) {
        if (!valid() || now() < fireReady && !(rule == INSTINCT && (skill == 400011001 || skill == 400011002))) return;
        Point point = present(target) ? new Point(target.getPosition()) : here();
        switch (rule) {
            case INSTINCT -> {
                if (skill == 400011001 || skill == 400011002) {
                    strike(8, point, 390 + 16 * level, 1, 6, m -> hits.containsKey(m.getObjectId()));
                } else if (skill == 1121008 || skill == 1121010) {
                    long pressed = now();
                    fireReady = pressed + 360;
                    int[][] size = {{-365,-260,-35,65}, {-400,-245,-50,90}, {-445,-160,130,130}};
                    Point center = here();
                    volley(pressed, owner.isFacingLeft(), 3, 120, i -> attack(i == 0 ? 1 : 5 + i, center,
                            size[i][0], size[i][1], size[i][2], size[i][3]));
                }
            }
            case UNITY -> {
                Point echo = unity.current();
                if (echo == null) return;
                var ref = SkillFactory.getSkill(skill);
                int rank = owner.getSkillLevel(skill);
                if (ref == null || rank <= 0 || rank > ref.getMaxLevel()) return;
                var attack = ref.getEffect(rank);
                if (attack == null || attack.getDamage() <= 0 || attack.getAttackCount() < 1) return;
                strike(1, echo, Math.max(1, attack.getDamage() * (25 + level / 2) / 100),
                        Math.min(15, attack.getAttackCount()), Math.clamp(attack.getMobCount(), 1, 15),
                        m -> hits.containsKey(m.getObjectId()));
            }
            case NOVA -> {
                if (skill == 2121003 || skill == 2141005) ignite();
            }
            case ICE_AGE -> {
                var ref = SkillFactory.getSkill(skill);
                if (ref == null || ref.getElement() != Element.LIGHTING) return;
                for (int oid : hits.keySet()) {
                    Monster struck = map.getMonsterByOid(oid);
                    if (present(struck)) {
                        Point hit = new Point(struck.getPosition());
                        if (iceContact(hit.x, hit.y, hit.x, hit.y)) break;
                    }
                }
            }
            case RAIN -> {
                fireReady = now() + 5000;
                series(0, 300, 9, i -> {
                    var area = rect(point, -330, -420, 330, 80);
                    int n = nearby(point, 550, 10, area).size();
                    int arrows = 7 + Math.min(8, Math.max(0, n - 1) * 2);
                    if (strike(1, point, 750 + level * 30, arrows, 10, area)) session.bowHit(400030002);
                });
            }
            case AFTERIMAGE -> {
                extendAfterimage(skill);
            }
            case QUIVER -> {
                if (skill != 400031029) quiverBurst(hits);
            }
            case SILHOUETTE -> {
                if (gauge.charges(rule, now()) <= 0 || owner.getMp() < 80 || !present(target)
                        || !owner.applyHpMpChange(0, 0, -80)) return;
                fireReady = now() + 7500;
                series(0, 90, 5, i -> {
                    if (strike(1, point, damage(), lines(), 1, m -> m == target)) session.bowHit(400031054);
                });
            }
            case SPREAD -> {
                if (skill != 4121007 && skill != 4121013) return;
                left = owner.isFacingLeft();
                int ways = skill == 4121007 ? 4 : 3;
                for (int i = 0; i < ways; i++) {
                    Point center = ahead(here(), 250, (2 * i - ways + 1) * 45);
                    strike(1, center, skill == 4121007 ? 290 : damage(), skill == 4121007 ? 3 : 4,
                            4, rect(center, -260, -65, 250, 65));
                }
            }
            case THROWING_TALISMAN -> {
                if (spent >= 46 || !throwing(skill)) return;
                int amount = Math.min(46 - spent, Math.clamp(hits.size(), 2, 4));
                if (!session.consumeAmmo(false, amount, null)) return;
                spent += amount;
                series(540, 90, amount, i -> strike(6, point, 475 + 19 * level, 5, 6,
                        rect(point, -200, -200, 200, 200)));
            }
            case ELYSION -> elysion();
            case WIND_WALL -> whirlwinds();
            case SPEAR -> {
                if (skill == 14121003 || skill == 400040008 || skill == 400041019 || skill == 400041094) return;
                var ref = SkillFactory.getSkill(skill);
                if (!throwing(skill) && (ref == null || ref.getElement() != Element.DARKNESS)) return;
                shadowSpears(hits);
            }
            case SERVANT -> {
                if (!throwing(skill)) return;
                var ref = SkillFactory.getSkill(skill);
                int rank = owner.getSkillLevel(skill);
                if (ref == null || rank <= 0 || rank > ref.getMaxLevel()) return;
                var attack = ref.getEffect(rank);
                if (attack == null || attack.getDamage() <= 0) return;
                if (strike(1, anchor, Math.max(1, attack.getDamage() * (45 + level) / 100),
                        Math.clamp(attack.getAttackCount(), 1, 15), Math.clamp(attack.getMobCount(), 1, 15),
                        m -> hits.containsKey(m.getObjectId()))) {
                    session.bats.servant(skill, anchor, landed);
                }
            }
            case LIGHTNING -> {
                if (!present(target) || !gauge.lightningReady(now(), false)) return;
                var found = nearby(point, 400, 4, m -> true);
                if (found.isEmpty()) return;
                gauge.lightningFired(now(), false);
                lightningChains(found);
            }
            case BLIZZARD -> iceBlock(skill, hits);
            default -> { }
        }
    }

    void shadowSpears(Map<Integer, Integer> hits) {
        hits.forEach((oid, lines) -> {
            if (lines > 0) shadowSpear(map.getMonsterByOid(oid));
        });
    }

    // 282 的 400041094.skillList 含暗影吞噬和暗影投掷收尾。
    // 每只仍在场的实际受击怪物各触发一次，不按伤害段数累加，也不重新选中附近的首领。
    void shadowSpear(Monster target) {
        if (rule != SPEAR || !valid() || map.isTown() || !present(target)) return;
        int oid = target.getObjectId();
        if (stacks.getOrDefault(oid, 0) >= 75) return;
        boolean giant = (count + 1) % 6 == 0;
        int rate = giant ? 828 + 34 * level : damage();
        if (!target.isBoss()) rate = rate * 125 / 100;
        if (jump(giant ? 6 : 1, new Point(target.getPosition()), target, rate, giant ? 6 : 2) != null) {
            count++;
            stacks.merge(oid, 1, Integer::sum);
        }
    }

    boolean iceContact(int x1, int y1, int x2, int y2) {
        if (rule != ICE_AGE || !valid() || now() < fireReady) return false;
        if (x2 < anchor.x - 240 || x1 > anchor.x + 240 || y2 < anchor.y - 605 || y1 > anchor.y + 20) return false;
        fireReady = now() + 100;
        attack(1, anchor, -600, -600, 600, 200);
        return true;
    }

    boolean preparePassive(Monster target) {
        passive = true;
        end = now() + 1000;
        if (present(target)) anchor = new Point(target.getPosition());
        if (rule == LIGHTNING) {
            if (!present(target)) return false;
            var targets = nearby(anchor, 400, 1, monster -> !monster.isBoss());
            if (targets.isEmpty()) return false;
            focus = targets.getFirst();
        }
        if (rule == WIND_WALL && nearby(here(), 700, 1, rect(here(), -500, -450, 500, 150)).isEmpty()) return false;
        return true;
    }

    void openPassive() {
        send(0, rule == LIGHTNING || rule == AFTERIMAGE ? here() : anchor, List.of());
        switch (rule) {
            case AFTERIMAGE -> {
                gauge.arrows = 0;
                for (int i = 0; i < 6; i++) at(start + i * 180L, this::afterimageShot);
            }
            case THROWING_TALISMAN -> {
                gauge.talismanAt = now() + 10000;
                strike(1, anchor, 475 + 19 * level, 5, 6, rect(anchor, -200, -200, 200, 200));
            }
            case LIGHTNING -> {
                gauge.lightningFired(now(), true);
                lightningChains(List.of(focus));
            }
            case WIND_WALL -> whirlwinds();
            default -> throw new IllegalStateException(rule.name());
        }
        arm();
    }

    // 282 skillList 及 083 暴风箭雨。子技能只由服务端命中回执触发。
    static boolean afterimageSource(int id) {
        return switch (id) {
            case 3001004, 3101005, 3101008, 3100010, 3111003, 3111016, 3121020, Bowmaster.HURRICANE,
                    3121015, 3121052, 400030002, 400031029, 400031054, 3141000, 3141001, 3141002,
                    3141003, 3101014, 3141015, 3141500 -> true;
            default -> false;
        };
    }

    void extendAfterimage(int skill) {
        long now = now();
        if (!passive && valid() && afterimageSource(skill) && now >= fireReady) {
            fireReady = now + 1000;
            // 282 累加在原截止时刻，空档期也消耗时间。超过 30 秒的部分不顺延。
            arrowsUntil = Math.min(end, arrowsUntil + 3000);
        }
    }

    private void activeAfterimage() {
        long next = now() + 250;
        if (now() < arrowsUntil) afterimageShot();
        if (valid()) at(next, this::activeAfterimage);
    }

    private void afterimageShot() {
        left = owner.isFacingLeft();
        Point center = here();
        strike(passive ? 6 : 1, center, 400 + 16 * level, 3, 1, rect(center, -600, -300, -10, 300));
    }

    private void quiverBurst(Map<Integer, Integer> hits) {
        if (count >= 18) return;
        var struck = hits.keySet().stream().map(map::getMonsterByOid).filter(this::present).toList();
        if (struck.isEmpty()) return;
        var boss = struck.stream().filter(Monster::isBoss).max(Comparator.comparingLong(Monster::getMaxHp)
                .thenComparingInt(Monster::getObjectId)).orElse(null);
        var positions = boss == null ? struck.stream().map(m -> new Point(m.getPosition())).toList()
                : List.of(new Point(boss.getPosition()));
        count++;
        long fired = now();
        fireReady = fired + 2000;
        // 每箭单独锁定本击坐标。延迟回调仍按原有次序消耗这六支箭。
        for (int i = 0; i < 6; i++) {
            Point impact = positions.get(Randomizer.nextInt(positions.size()));
            at(fired + i * 50L, () -> {
                if (attack(1, impact, -120, -120, 120, 120)) session.bowHit(400031029);
            });
        }
    }

    private void lightningChains(List<Monster> roots) {
        boolean strong = !passive && roots.size() == 1;
        int rate = strong ? 400 + 16 * level : damage();
        int segments = strong ? 7 : lines();
        int phase = strong ? 6 : 1;
        var candidates = map.getMonsters().stream().filter(Monster.class::isInstance).map(Monster.class::cast).toList();
        var used = new HashSet<Integer>();
        var origins = new ArrayList<Point>();
        Point caster = here();
        for (var root : roots) {
            if (!valid()) return;
            if (!used.add(root.getObjectId()) || !present(root) || passive && root.isBoss()) continue;
            Point hit = jump(phase, caster, root, rate, segments);
            if (hit != null) origins.add(hit);
        }

        // 083 适配：同轮各链不抢同一个目标，按距离再按 OID；w=10 按初始倍率逐跳扣减。
        for (int hop = 1; hop < Math.min(5, targets()) && !origins.isEmpty(); hop++) {
            var next = new ArrayList<Point>();
            for (Point from : origins) {
                if (!valid()) return;
                var target = candidates.stream()
                        .filter(m -> !used.contains(m.getObjectId()) && m.getPosition() != null
                                && from.distanceSq(m.getPosition()) <= 400L * 400)
                        .filter(m -> present(m) && (!passive || !m.isBoss()))
                        .min(Comparator.comparingDouble((Monster m) -> from.distanceSq(m.getPosition()))
                                .thenComparingInt(Monster::getObjectId)).orElse(null);
                if (target == null) continue;
                used.add(target.getObjectId());
                Point hit = jump(phase, from, target, rate * (100 - 10 * hop) / 100, segments);
                if (hit != null) next.add(hit);
            }
            origins = next;
        }
    }

    private void whirlwinds() {
        if (now() < gauge.windAt) return;
        Point center = here();
        var enemies = nearby(center, 700, 3, rect(center, -500, -450, 500, 150));
        if (enemies.isEmpty()) return;
        gauge.windAt = now() + 2000;
        for (int i = 0; i < 3; i++) {
            var enemy = enemies.get(i % enemies.size());
            int rate = (425 + 17 * level) / (i < enemies.size() ? 1 : 2);
            strike(1, new Point(enemy.getPosition()), rate, 5, 1, mob -> mob == enemy);
        }
    }

    static boolean throwing(int id) {
        return id == 4001344 || id == 4101005 || id == 4121007 || id == 4121013 || id == NightWalker.TRIPLE_THROW
                || id == NightWalker.LUCKY_SEVEN || id == 14121001 || id == 14121002;
    }
}
