package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.client.SkillFactory;
import org.gms.server.life.Element;
import org.gms.util.PacketCreator;

import java.awt.Point;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.ScheduledFuture;

import static org.gms.server.VSkillRule.*;

/** 083 缺少的日月姿态、战神斗气及比耀德按键链。按同一 Session 串行，角色离图即撤销。 */
final class VSkillStance {
    static final int MOON = 11001024, SUN = 11001025;
    static final int RUSH = 21110016, MAXIMUM = 21120003;
    static final int BEYOND = 21121022;
    private static final int[] ATTACKS = {BEYOND, 21121016, 21121017};
    private static final int COMBO = 21100019;
    private final VSkillExpansion.Session session;
    private final Character owner;
    private int mode;
    private int level;
    private long expires;
    private long nextSwing;
    private boolean used;
    private ScheduledFuture<?> timer;
    private ScheduledFuture<?> periodic;

    VSkillStance(VSkillExpansion.Session session) {
        this.session = session;
        this.owner = session.owner;
    }

    static boolean handles(int id) {
        return id == MOON || id == SUN || id == RUSH || id == MAXIMUM
                || id == BEYOND || id == 21121016 || id == 21121017;
    }

    boolean use(int id) {
        if (id == BEYOND) return beyond();
        if (id == 21121016 || id == 21121017) return false;
        boolean dawn = id == MOON || id == SUN;
        if (!(dawn ? FLARE : ADRENALINE).accepts(owner)) return false;
        int rank = owner.getSkillLevel(id);
        var skill = SkillFactory.getSkill(id);
        if (skill == null || rank <= 0 || rank > skill.getMaxLevel() || rank > 30) return false;
        var effect = skill.getEffect(rank);
        if (effect == null || effect.getSourceId() != id) return false;
        if (mode == id) {
            if (dawn) release(id);
            return true;
        }
        if (owner.skillIsCooling(id)) return false;
        int duration = Integer.MAX_VALUE;
        if (id == RUSH) {
            if (mode != 0 || owner.getSkillLevel(COMBO) < 19 || owner.getCombo() < 1000) return false;
            duration = 15000 + (owner.getLevel() >= 180 && owner.getSkillLevel(21120064) >= 1 ? 5000 : 0);
            owner.setCombo((short) 0);
        } else if (id == MAXIMUM) {
            if (!active(RUSH) || owner.getSkillLevel(RUSH) < 20) return false;
            int extra = Math.ceilDiv(Math.clamp(owner.getSkillLevel(ADRENALINE.id), 0, 30), 6);
            duration = (2 + rank / 10 + extra) * 1000;
            owner.sendPacket(PacketCreator.skillCooldown(id, 120));
            owner.addCooldown(id, session.offset + session.time(), 120_000);
        }
        stop(false);
        mode = id;
        level = rank;
        used = false;
        expires = session.time() + duration;
        session.updateBonus();
        VSkillTimeline.send(session, id, rank, 0, here(), owner.isFacingLeft(), duration, List.of());
        if (!dawn) {
            long expected = expires;
            timer = TimerManager.getInstance().schedule(() -> {
                synchronized (session) {
                    if (mode == id && expires == expected) stop(session.present());
                }
            }, duration);
        }
        return true;
    }

    boolean active(int id) {
        if (id != mode || mode == 0) return false;
        if (session.time() >= expires || owner.getSkillLevel(mode) < level
                || !(id == MOON || id == SUN ? FLARE : ADRENALINE).accepts(owner)) {
            stop(false);
            return false;
        }
        return true;
    }

    int adrenaline() {
        if (used) return 0;
        if (active(MAXIMUM)) return MAXIMUM;
        return active(RUSH) ? RUSH : 0;
    }

    void consume() {
        if (mode == RUSH || mode == MAXIMUM) used = true;
    }

    double multiplier() {
        return mode == SUN ? 1 + (5 + level / 2) / 100.0 : 1;
    }

    void release(int id) {
        if (id == mode) stop(false);
    }

    void close() {
        if (periodic != null) periodic.cancel(false);
        periodic = null;
        stop(false);
    }

    private void stop(boolean refund) {
        if (mode == 0) return;
        int previous = mode;
        mode = 0;
        used = false;
        if (timer != null) timer.cancel(false);
        timer = null;
        session.updateBonus();
        if (refund && (previous == RUSH || previous == MAXIMUM)) owner.setCombo((short) 500);
        session.map.broadcastMessage(owner, PacketCreator.skillCancel(owner, previous), true);
    }

    // Tms282AranPeriodicCombo：5秒增加30点，卡顿不补发，离图或资源无效即终止。
    void hit() {
        if (owner.getJob() != Job.ARAN4 || mode != 0 || owner.getSkillLevel(COMBO) <= 0
                || !ADRENALINE.accepts(owner) || owner.getCombo() < 1) return;
        if (owner.getCombo() >= 1000) {
            if (session.ready()) use(RUSH);
        } else if (periodic == null) {
            periodic = TimerManager.getInstance().schedule(() -> {
                synchronized (session) {
                    periodic = null;
                    if (!session.present() || mode != 0 || owner.getSkillLevel(COMBO) <= 0
                            || !ADRENALINE.accepts(owner) || owner.getCombo() < 1) return;
                    owner.setCombo((short) Math.min(1000, owner.getCombo() + 30));
                    hit();
                }
            }, 5000);
        }
    }

    private Point here() {
        return new Point(owner.getPosition());
    }

    private boolean beyond() {
        if (!TIGER.accepts(owner) || owner.getSkillLevel(21110031) < 20) return false;
        long now = session.time();
        if (now < nextSwing) return false;
        int rank = owner.getSkillLevel(BEYOND);
        if (rank <= 0 || rank > 30) return false;
        var chain = session.gauge;
        if (now >= chain.beyondUntil) chain.beyond = 0;
        if (chain.beyond == 3) {
            boolean tiger = session.start(TIGER, 0, BEYOND);
            chain.beyond = 0;
            if (tiger) {
                nextSwing = now + 300;
                session.map.broadcastMessage(owner, PacketCreator.skillCancel(owner, BEYOND), true);
                return true;
            }
        }
        int step = chain.beyond;
        int id = ATTACKS[step];
        var skill = SkillFactory.getSkill(id);
        if (skill == null || skill.getMaxLevel() < rank || owner.skillIsCooling(BEYOND)) return false;
        var cost = skill.getEffect(rank);
        if (cost == null || cost.getSourceId() != id || cost.getMpCon() <= 0 || !cost.canPayVSkillCost(owner)
                || !cost.applyTo(owner)) return false;
        nextSwing = now + 300;
        boolean left = owner.isFacingLeft();
        Point origin = here();
        var landed = new LinkedHashMap<Integer, Integer>();
        var strike = new VSkillImpact(id, 290 + 4 * rank, 5, 6, 100, 30, false, false, Element.NEUTRAL, mob -> {
            int x = (mob.getPosition().x - origin.x) * (left ? 1 : -1);
            int y = mob.getPosition().y - origin.y;
            return x >= -450 && x <= 25 && y >= -250 && y <= 70;
        }, mob -> landed.put(mob.getObjectId(), 5));
        if (step == 0) VSkillTimeline.send(session, BEYOND, rank, 0, origin, left, 9000, List.of());
        var points = new VSkillHit(owner, session.map, rank).applySpecial(strike, origin, session::present);
        if (!session.present()) return true;
        VSkillTimeline.send(session, BEYOND, rank, step == 0 ? 1 : 5 + step, origin, left, 9000 - step * 3000, points);
        if (landed.isEmpty()) {
            chain.beyond = 0;
        } else {
            if (mode == 0 && owner.getSkillLevel(COMBO) > 0) {
                owner.setCombo((short) Math.min(1000, owner.getCombo() + 1));
            }
            VSkillExpansion.ownerHit(owner, id, landed);
        }
        return true;
    }
}
