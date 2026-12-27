package org.gms.server;

import org.gms.client.Character;
import org.gms.server.life.Monster;
import org.gms.util.PacketCreator;

import java.awt.Point;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.gms.server.VSkillRule.*;

/** 投射、追踪、固定区域和龙神融合。坐标为面朝左时的相对像素。 */
abstract class VSkillArea extends VSkillTimeline {
    private static final int[][] DRAGON = {
            {180, -360, -260, 100, 5}, {450, -400, -245, 100, 10}, {720, -400, -245, 100, 10},
            {1170, -400, -245, 100, 10}, {1530, -400, -400, 100, 10}, {1890, -480, -430, 210, 10}
    };
    private final Set<Integer> dots = new HashSet<>();
    private int seeking;
    private long seekUntil;
    private int elapsed;

    VSkillArea(VSkillExpansion.Session session, VSkillRule rule, int level, StatEffect effect, int trigger) {
        super(session, rule, level, effect, trigger);
    }

    final void dragon() {
        for (int[] rect : DRAGON) {
            after(rect[0], () -> attack(1, anchor, rect[1], rect[2], rect[3], rect[4]));
        }
    }

    final void transform(VSkillRule next) {
        if (source != BREAK || rule == RECALL || !valid()) return;
        reset();
        map.broadcastMessage(owner, PacketCreator.skillCancel(owner, rule.id), true);
        rule = next;
        end = now() + 3000;
        send(0, anchor, List.of());
        if (rule == BREATH) {
            series(820, 240, 10, i -> strike(1, anchor, 800 + 32 * level, 7, 12,
                    rect(anchor, -990, -500, 20, 150)));
        } else {
            series(320, 500, 6, i -> strike(1, anchor, 264 + 11 * level, 3, 12,
                    rect(anchor, -155, -275, 155, 35)));
        }
        arm();
    }

    final void thor() {
        for (int i = 0; i < 4; i++) {
            after(570 + i * 480, () -> {
                var targets = nearby(anchor, 500, 1, mob -> !visited.contains(mob.getObjectId()));
                if (targets.isEmpty()) return;
                var target = targets.getFirst();
                visited.add(target.getObjectId());
                anchor = new Point(target.getPosition());
                if (strike(1, anchor, damage(), 6, 1, 50, 0, m -> m == target)) {
                    var center = new Point(anchor);
                    after(210, () -> strike(6, center, 275 + 11 * level, 9, 6,
                            rect(center, -240, -240, 240, 240)));
                }
            });
        }
    }

    final void auraPulse() {
        Point center = here();
        if (!strike(1, center, damage(), 5, 3, rect(center, -420, -225, 420, 150))) return;
        int amount = owner.getCurrentMaxHp() * 3 / 100;
        if (owner.getHp() < owner.getCurrentMaxHp()) owner.addHP(amount);
        else shield = Math.min(owner.getCurrentMaxHp() * (15 + level / 2) / 100, shield + amount * 3 / 4);
    }

    final void darkSlashes() {
        if (fixed) return;
        fixed = true;
        send(6, here(), List.of());
        series(600, 30, 11, i -> {
            Point center = here();
            strike(6, center, 420 + 16 * level, 13, 8, rect(center, -600, -600, 600, 300));
        });
    }

    final int burns() {
        return nearby(here(), 700, 10, VSkillGauge::burning).size();
    }

    final void homing() {
        int max = rule == PUNISHER ? 15 + burns() : 10;
        seeking = max;
        seekUntil = end;
        if (rule == PUNISHER) send(7, new Point(max, 0), List.of());
        after(rule == PUNISHER ? 2000 : 180, this::seek);
    }

    private void seek() {
        if (seeking <= 0 || now() >= seekUntil) return;
        Monster target = nearest(here(), 650);
        if (target == null) {
            after(180, this::seek);
            return;
        }
        int oid = target.getObjectId();
        boolean fire = rule == PUNISHER;
        int rate = visited.contains(oid) ? damage() * (fire ? 55 : 85) / 100 : damage();
        if (strike(1, new Point(target.getPosition()), rate, lines(), 1, m -> m == target)) {
            visited.add(oid);
            dot(target, fire ? 8 : 9, fire ? 200 + 3 * level : 500 + 20 * level);
        }
        if (--seeking > 0) after(fire ? 20 : 90, this::seek);
    }

    /** 火球与妖精气息各有寻敌期限。到期停止寻找和播放，已命中的持续伤害按首次命中时刻单独结算。 */
    final boolean retireSearch() {
        if (seekUntil == 0 || now() < seekUntil || end <= seekUntil || session.active.get(source) != this) return false;
        session.active.remove(source, this);
        session.lingering.add(this);
        map.broadcastMessage(owner, PacketCreator.skillCancel(owner, rule.id), true);
        return true;
    }

    private void dot(Monster mob, int seconds, int percent) {
        if (!dots.add(mob.getObjectId())) return;
        if (seekUntil != 0) {
            boolean split = end == seekUntil;
            // 最后一跳保留一次短调度容差；不按延迟的时长补发丢失的段数。
            end = Math.max(end, now() + seconds * 1000L + 250);
            if (split && end > seekUntil) after((int) Math.max(0, seekUntil - now()), this::retireSearch);
        }
        // 毒雾新星的 6 阶段专属主动引爆。持续伤害照常结算，仅切换表现事件。
        int phase = rule == NOVA ? 7 : 6;
        series(1000, 1000, seconds, i -> {
            if (present(mob)) strike(phase, new Point(mob.getPosition()), percent, 1, 1, m -> m == mob);
        });
    }

    final void nova() {
        // 每个目标最多接触一个毒云。用服务器圆环范围检查，不信任客户端报告的云数量。
        series(120, 120, 20, i -> {
            int radius = 35 * (i + 1);
            var origin = ahead(anchor, 0, -170);
            if (fixed || !strike(1, origin, damage(), lines(), 12, m -> {
                double distance = origin.distance(m.getPosition());
                return !visited.contains(m.getObjectId()) && Math.abs(distance - radius) <= 85;
            })) return;
            for (Monster mob : landed) {
                visited.add(mob.getObjectId());
                dot(mob, 10, 300 + 12 * level);
            }
        });
    }

    final void ignite() {
        if (fixed || now() - start < 1000 || now() - start > 2500) return;
        fixed = true;
        series(0, 90, 3, i -> {
            boolean hit = strike(6, anchor, 675 + 27 * level, 12, 12,
                    m -> visited.contains(m.getObjectId()) && anchor.distanceSq(m.getPosition()) <= 700L * 700);
            // 即使首跳没有实扣目标，已引爆的毒云也必须从两端消失。
            if (i == 0 && !hit) send(6, anchor, List.of());
        });
    }

    final void lightningWall() {
        // 每一段都依赖上一段终点，不能跳过迟到的位移或第一道原地雷击。
        for (int i = 0; i < 8; i++) {
            boolean first = i == 0;
            at(start + 300 + i * 210L, () -> lightningStep(first));
        }
    }

    private void lightningStep(boolean first) {
        if (!first && !fixed) {
            Point step = ahead(anchor, 200, 0);
            if (crossesWall(map.getFootholds(), anchor, step)) fixed = true;
            if (!fixed) anchor = step;
        }
        int top = first ? -600 : -695;
        strike(first ? 1 : 6, anchor, 380 + 16 * level, 15, 12, rect(anchor, -150, top, 150, 10));
        contactIce(anchor.x - 150, anchor.y + top, anchor.x + 150, anchor.y + 10);
    }

    // 极冰雷域由雷魔法触碰结构物触发，雷墙或球体经过空地也算。只查询本次施法者的结构物。
    private void contactIce(int x1, int y1, int x2, int y2) {
        var ice = session.active.get(ICE_AGE);
        if (ice != null && valid()) ice.iceContact(x1, y1, x2, y2);
    }

    final void jupiter() {
        series(420, 330, 120, i -> {
            Point from = new Point(anchor);
            if (!present(focus)) {
                focus = null;
                session.detach();
                if (elapsed >= 1200) {
                    stop();
                    return;
                }
                int step = Math.min(198, 1200 - elapsed);
                anchor = ahead(anchor, step, 0);
                elapsed += step;
                var candidates = nearby(anchor, 400, 1, rect(from, -step - 80, -130, 80, 35));
                if (!candidates.isEmpty()) focus = candidates.getFirst();
            } else {
                // 已附着时只看当前怪物，瞬移经过的空隙不能再扫到结构物。
                from = new Point(focus.getPosition());
            }
            if (focus == null) {
                send(1, anchor, List.of());
            } else {
                anchor = new Point(focus.getPosition());
                if (strike(1, anchor, damage(), 8, 1, m -> m == focus)) {
                    count++;
                    if (present(focus) && valid()) session.attach(focus, end);
                    strike(6, anchor, 243 + 9 * level, 4, 2,
                            rect(anchor, -450, -400, 450, 225).and(m -> m != focus));
                }
                if (!present(focus)) {
                    session.detach();
                }
            }
            // 飞行只在水平方向扫过，贴附点的竖向偏差按该点单独判定。
            contactIce(Math.min(from.x, anchor.x) - 80, from.y - 130,
                    Math.max(from.x, anchor.x) + 80, from.y + 35);
            if (anchor.y != from.y) contactIce(anchor.x - 80, anchor.y - 130, anchor.x + 80, anchor.y + 35);
            if (count >= 30) stop();
        });
    }

    final void peace() {
        Point initial = new Point(anchor);
        series(780, 350, 6, i -> {
            if (fixed) return;
            anchor = ahead(initial, Math.min(600, 140 * i), 0);
            boolean contact = strike(1, anchor, damage(), 4, 6, rect(anchor, -110, -110, 110, 110));
            for (var member : allies()) {
                if (anchor.distanceSq(member.getPosition()) > 110L * 110 || member.getHp() >= member.getCurrentMaxHp()) continue;
                member.addHP(owner.getCurrentMaxHp() * (15 + level) / 100);
                contact = true;
            }
            if (contact && ++count >= 6) peaceFinish();
        });
        after(2530, this::peaceFinish);
    }

    final List<Character> allies() {
        var members = new ArrayList<Character>();
        members.add(owner);
        if (owner.getPartyId() > 0) {
            for (var ally : owner.getPartyMembersOnSameMap()) {
                if (ally != owner && ally.isAlive() && ally.isLoggedInWorld() && ally.getMap() == map
                        && ally.getPartyId() == owner.getPartyId()) members.add(ally);
            }
        }
        return members;
    }

    final void peaceFinish() {
        if (fixed) return;
        fixed = true;
        send(6, anchor, List.of());
        after(630, () -> {
            var range = rect(anchor, -350, -350, 430, 300);
            strike(6, anchor, 350 + 14 * level, 12, 15, range);
            for (var member : allies()) {
                if (member == owner || anchor.distanceSq(member.getPosition()) <= 350L * 350) {
                    VSkillAuras.peace(owner, member, 17 + level / 5);
                }
            }
            stop();
        });
    }

    final void gale() {
        series(0, 150, 67, i -> {
            Monster target = nearest(anchor, 1300);
            int step = landed.isEmpty() ? 30 : 15;
            if (target != null) anchor.translate(Math.clamp(target.getPosition().x - anchor.x, -step, step), 0);
            var box = rect(anchor, -120, -570, 120, 0);
            if (strength == 1) strike(1, anchor, damage(), 3, 10, box);
            else {
                strike(6, anchor, 785 + 31 * level, 3, 15, box);
                if (strength == 3) strike(7, anchor, 375 + 19 * level, 3, 15, box);
            }
        });
    }

    final void shark() {
        Point initial = new Point(anchor);
        for (int i = 0; i <= 4; i++) {
            int step = Math.min(390, i * 100);
            after(540 + step, () -> {
                anchor = ahead(initial, step * 650 / 390, 0);
                var area = rect(anchor, -150, -120, 150, 120);
                if (strike(1, anchor, damage() + (strength == 5 ? 200 : 0), 7, 15 - visited.size(),
                        area.and(m -> !visited.contains(m.getObjectId())))) {
                    for (var target : landed) visited.add(target.getObjectId());
                    if (visited.size() >= 15) stop();
                }
            });
        }
    }
}
