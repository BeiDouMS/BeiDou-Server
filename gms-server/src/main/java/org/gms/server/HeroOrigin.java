package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Job;
import org.gms.net.packet.OutPacket;
import org.gms.net.packet.Packet;
import org.gms.server.life.Element;
import org.gms.server.maps.MapleMap;
import org.gms.service.HeroOriginCooldown;
import org.gms.service.VCoreEvents;
import org.gms.util.PacketCreator;

import java.awt.Point;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/** 魂灵巨剑。近战包只负责起手，目标和伤害由原地的两阶段攻击逐轮重新计算。 */
public final class HeroOrigin {
    public static final int SLASH = 1141500;
    public static final int FINISH = 1141501;
    static final int SLASHES = 33;
    static final int ROUNDS = SLASHES + 48;
    static final int END = 7080;
    private static final ConcurrentHashMap<Integer, HeroOrigin> ACTIVE = new ConcurrentHashMap<>();

    @FunctionalInterface
    interface Scheduler {
        ScheduledFuture<?> schedule(Runnable action, long delay);
    }

    private final Character owner;
    private final Client client;
    private final MapleMap field;
    private final int cid;
    private final int level;
    private final Point center;
    private final LongSupplier clock;
    private final Scheduler scheduler;
    private long start;
    private volatile ScheduledFuture<?> pending;
    private int next;

    private HeroOrigin(Character owner, int level, LongSupplier clock, Scheduler scheduler) {
        this.owner = owner;
        this.client = owner.getClient();
        this.field = owner.getMap();
        this.cid = owner.getId();
        this.level = level;
        this.center = new Point(owner.getPosition());
        this.clock = clock;
        this.scheduler = scheduler;
    }

    public static void start(Character owner, int level, StatEffect effect, Packet startup, long serverTime) {
        start(owner, level, effect, startup, serverTime, () -> TimeUnit.NANOSECONDS.toMillis(System.nanoTime()),
                (job, delay) -> TimerManager.getInstance().schedule(job, delay));
    }

    static void start(Character owner, int level, StatEffect effect, Packet startup, long serverTime,
                      LongSupplier clock, Scheduler scheduler) {
        if (effect.getSourceId() != SLASH || level < 1 || level > 30 || effect.getCooldown() <= 0
                || owner.getPosition() == null || owner.getMap() == null) {
            owner.sendPacket(PacketCreator.enableActions());
            return;
        }
        var cast = new HeroOrigin(owner, level, clock, scheduler);
        if (ACTIVE.putIfAbsent(cast.cid, cast) != null) {
            owner.sendPacket(PacketCreator.enableActions());
            return;
        }
        boolean armed = false;
        try {
            if (!cast.activate(effect, serverTime)) {
                owner.sendPacket(PacketCreator.enableActions());
                return;
            }
            if (!cast.live()) return;
            // 起手与命中对同一张地图可见，不能按普通攻击的 850 像素截断旁观者。
            cast.field.broadcastMessage(owner, startup, false, false);
            VCoreEvents.skill(owner);
            cast.arm();
            armed = true;
        } finally {
            if (!armed) cast.stop();
        }
    }

    private boolean activate(StatEffect effect, long serverTime) {
        // 与 Character.saveCooldowns 的快照互斥，避免预写完成而内存尚未更新时注销。
        synchronized (owner) {
            if (!live() || owner.skillIsCooling(SLASH) || !effect.canPayVSkillCost(owner)) return false;
            long duration = TimeUnit.SECONDS.toMillis(effect.getCooldown());
            var store = HeroOriginCooldown.getInstance();
            var row = store.reserve(cid, serverTime, duration);
            if (row == null) return false;
            boolean paid = false;
            try {
                if (!live() || owner.skillIsCooling(SLASH)) return false;
                paid = effect.applyTo(owner);
                if (!paid) return false;
            } finally {
                if (!paid) store.cancel(row);
            }
            owner.addCooldown(SLASH, row.getStarttime(), duration);
            // 落盘耗时不挤占第一轮 840ms 前摇，更不能令后续轮次立即补发。
            start = clock.getAsLong();
            owner.sendPacket(PacketCreator.skillCooldown(SLASH, (int) Math.ceilDiv(duration, 1000L)));
            return true;
        }
    }

    private boolean live() {
        return ACTIVE.get(cid) == this && client != null && client.getPlayer() == owner
                && owner.getClient() == client && owner.isLoggedInWorld() && owner.isAlive()
                && !owner.isBanned() && owner.getJob() == Job.HERO
                && !owner.isChangingMaps() && owner.getMap() == field && field.getCharacterById(cid) == owner
                && !field.isOwnershipRestricted(owner);
    }

    private boolean inTime() {
        return live() && clock.getAsLong() - start < END;
    }

    static void leave(Character owner) {
        var cast = ACTIVE.get(owner.getId());
        if (cast != null && cast.owner == owner) cast.stop();
    }

    private void stop() {
        ACTIVE.remove(cid, this);
        var task = pending;
        if (task != null) task.cancel(false);
    }

    // 282 common.u/v2 确定轮数。逐轮偏移按 MapleDpm SpiritCaliberSlash/Finish 的多段间隔累加。
    static int offset(int round) {
        if (round < 0 || round > ROUNDS) throw new IllegalArgumentException("round " + round);
        if (round == ROUNDS) return END;
        if (round < SLASHES) return 840 + 60 * round;
        if (round < SLASHES + 24) return 4020 + 30 * (round - SLASHES);
        return 5550 + 30 * (round - SLASHES - 24);
    }

    private synchronized void arm() {
        int round = next;
        long delay = Math.max(1L, start + offset(round) - clock.getAsLong());
        pending = scheduler.schedule(() -> pulse(round), delay);
        if (ACTIVE.get(cid) != this) pending.cancel(false);
    }

    private synchronized void pulse(int round) {
        if (next != round || ACTIVE.get(cid) != this) return;
        boolean armed = false;
        try {
            long elapsed = clock.getAsLong() - start;
            if (!live() || elapsed >= END) return;
            if (elapsed >= offset(round)) {
                next++;
                // 某只怪物的扣血或广播可能跨过动作终点。每次主伤和追伤前都要再看时间。
                new VSkillHit(owner, field, level, round, this::live).applySpecial(impact(round), center, this::inTime);
            }
            if (inTime()) {
                arm();
                armed = true;
            }
        } finally {
            if (!armed) stop();
        }
    }

    private VSkillImpact impact(int round) {
        boolean finish = round >= SLASHES;
        int ignore = (level >= 10 ? 20 : 0) + (level >= 30 ? 30 : 0);
        // 两模板 lt/rb 相同，1141501 的 ignoreCounter 只豁免反伤，物理免疫仍由 VSkillHit 判定。
        return new VSkillImpact(finish ? FINISH : SLASH, (finish ? 230 : 232) + 8 * level,
                finish ? 15 : 14, 15, 0, ignore, finish, false, Element.NEUTRAL,
                mob -> Math.abs((long) mob.getPosition().x - center.x) <= 1200
                        && Math.abs((long) mob.getPosition().y - center.y) <= 800, mob -> {});
    }

    static int bossDamage(int level) {
        return (level >= 20 ? 20 : 0) + (level >= 30 ? 30 : 0);
    }

    static int lineCount(long[] lines, long applied) {
        int count = 0;
        while (applied > 0 && count < lines.length) applied -= lines[count++];
        return count;
    }

    /** 旧 0xF6 的首行保持不变。附加阶段、从零开始的轮号、实扣行数和余下各行。 */
    static Packet feedback(int oid, int skin, int cid, byte element, byte tag, int round,
                           long[] lines, long applied, int criticalMask) {
        int count = lineCount(lines, applied);
        long first = Math.min(applied, lines[0]);
        var packet = (OutPacket) PacketCreator.skillHit(oid, first, skin, cid, element, tag);
        packet.writeInt(round < SLASHES ? SLASH : FINISH);
        packet.writeByte(round);
        packet.writeByte(count);
        long remaining = applied - first;
        for (int i = 1; i < count; i++) {
            long line = Math.min(remaining, lines[i]);
            packet.writeLong(line);
            remaining -= line;
        }
        // 第 0 位对应首段。抢杀或残血截断后，只要可见各段均未暴击，就保持原包长度。
        int visibleCriticals = criticalMask & ((1 << count) - 1);
        if (visibleCriticals != 0) packet.writeShort(visibleCriticals);
        return packet;
    }
}
