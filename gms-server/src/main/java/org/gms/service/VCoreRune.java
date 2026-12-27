package org.gms.service;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.SkillFactory;
import org.gms.server.BlessedHammer;
import org.gms.server.VSkillCast;
import org.gms.server.TimerManager;
import org.gms.server.life.Monster;
import org.gms.server.maps.MapleMap;

import java.awt.Point;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntSupplier;

/** 282 野外符文。S9 原生界面发四次方向请求，服务器独占地图状态、题目、时钟与领奖决定。 */
public final class VCoreRune {
    private VCoreRune() {}
    static final int SKILL = 80002280;
    static final long TIMEOUT = 60_000, COOLDOWN = 240_000, RESPAWN = 300_000, BUFF = 180_000;
    // RuneStoneAction 的原顺序。0下、1上、2左、3右。
    private static final String[] PUZZLES = {
            "2300", "2311", "2323", "2002", "2033", "1233", "1030", "0101", "0233", "0021",
            "0033", "0301", "0132", "0022", "3223", "3112", "3100", "3130", "3002", "3133"
    };
    static final int NONE = 255, DISTANCE = 100;
    static final int SYNC = 0, BEGIN = 1, STEP = 2, WON = 3, CLOSE = 4, REJECT = 5, USED = 6;
    static final int FIELD = 1, MISSING = 2, COOLING = 3, LEVEL = 4, FAR = 5, WRONG = 6, EXPIRED = 7,
            CANCEL = 8, CHANGED = 9, SESSION = 10, INVALID = 11, UNAVAILABLE = 12;
    private static final Engine LIVE = new Engine(() -> ThreadLocalRandom.current().nextInt(PUZZLES.length));

    public record Request(int op, int mapId, int stone, int attempt, int index, int direction) {
        boolean valid() {
            boolean empty = index == 0 && direction == 0;
            return switch (op) {
                case 0 -> stone == 0 && attempt == 0 && empty;
                case 1 -> stone > 0 && attempt == 0 && empty;
                case 2 -> stone > 0 && attempt > 0 && index >= 0 && index < 4 && direction >= 0 && direction < 4;
                case 3 -> stone > 0 && attempt > 0 && empty;
                default -> false;
            };
        }
    }

    record Reply(int op, int mapId, int stone, int attempt, int type, int x, int y, int step, String pattern,
                 int remaining, int cooldown, int buff, int buffType, int reason, int effect) {
        Reply broadcast(int owner) {
            return new Reply(USED, mapId, stone, owner, type, x, y, 4, "0000", remaining, 0, buff, buffType, 0, effect);
        }
    }

    record Spawn(int type, int x, int y) {}
    record Stone(int serial, Spawn spawn, long nextSpawn) {}
    record Actor(Character chr, Client client, MapleMap map, int id, int mapId, int x, int y) {
        static Actor capture(Character chr) {
            var map = chr.getMap();
            Point p = chr.getPosition();
            return new Actor(chr, chr.getClient(), map, chr.getId(), map == null ? -1 : map.getId(),
                    p == null ? Integer.MAX_VALUE : p.x, p == null ? Integer.MAX_VALUE : p.y);
        }
    }

    static boolean ready() { return VCoreRuneEffects.ready(0); }

    public static int experiencePercent(Character chr) {
        return chr == null ? 0 : LIVE.bonus(chr.getId(), System.currentTimeMillis());
    }

    public static long limitCooldown(Character chr, int skill, long millis) {
        return limitCooldown(skill, millis, chr != null && LIVE.skillActive(chr.getId(), System.currentTimeMillis()));
    }

    static long limitCooldown(int skill, long millis, boolean active) {
        // 282 FixCoolTime.nOption=5 是生效门槛，80001878 的本地化说明明确固定为 2 秒。
        if (!active || millis < 5000 || skill <= 0 || skill == 5221999 || skill / 1000 == 400007
                || millis == Long.MAX_VALUE) return millis;
        var template = SkillFactory.getSkill(skill);
        return template == null || template.isNotCooltimeReset() ? millis : 2000;
    }

    public static void leave(Character chr) {
        if (chr == null) return;
        LIVE.leave(chr);
        VCoreRuneEffects.leave(chr);
        VSkillCast.leave(chr);
        BlessedHammer.leave(chr);
    }

    /** 旧命令只负责重新同步或取消，不能提交答案、绕开距离或结算。 */
    public static void command(Character chr, String[] args) {
        if (chr == null || args == null || args.length == 0 || !"rune".equalsIgnoreCase(args[0])) return;
        if (args.length == 2 && ("cancel".equalsIgnoreCase(args[1]) || "取消".equals(args[1]))) {
            LIVE.cancel(chr);
            chr.dropMessage(5, "已取消符文挑战。");
        } else {
            chr.dropMessage(5, "靠近野外符文后，在游戏界面按提示完成四次方向输入。");
        }
        handle(chr, new Request(0, chr.getMapId(), 0, 0, 0, 0));
    }

    private static int check(Actor a) {
        var c = a.chr;
        var client = a.client;
        var map = a.map;
        if (client == null || client.getPlayer() != c || c.getClient() != client || !c.isAlive()
                || !c.isLoggedInWorld() || map == null || c.getMap() != map || map.getCharacterById(a.id) != c)
            return SESSION;
        if (map.isTown() || map.isEventMap() || c.getEventInstance() != null || map.getEventInstance() != null)
            return FIELD;
        return 0;
    }

    // S9 无 bossMobID。只接受频道主地图且有常规刷怪点，排除活动图、实例与当前有首领的地图。
    static int eligible(Actor a, ArrayList<Monster> candidates) {
        int blocked = check(a);
        if (blocked != 0) return blocked;
        var channel = a.client.getChannelServer();
        if (channel == null || channel.getMapFactory() == null
                || channel.getMapFactory().getMaps().get(a.mapId) != a.map
                || a.map.findClosestSpawnpoint(new Point(a.x, a.y)) == null) return FIELD;
        int minimum = Integer.MAX_VALUE;
        for (var mob : a.map.getAllMonsters()) {
            if (mob.isBoss()) return FIELD;
            if (!mob.isAlive() || mob.isFake() || mob.getStats().isFriendly()) continue;
            candidates.add(mob);
            minimum = Math.min(minimum, mob.getLevel());
        }
        if (candidates.isEmpty()) return MISSING;
        return a.chr.getLevel() < minimum ? LEVEL : 0;
    }

    private static Spawn place(MapleMap field, ArrayList<Monster> mobs) {
        var tree = field.getFootholds();
        if (tree == null || mobs.isEmpty()) return null;
        var random = ThreadLocalRandom.current();
        int start = random.nextInt(mobs.size());
        for (int i = 0; i < mobs.size(); i++) {
            Point p = mobs.get((start + i) % mobs.size()).getPosition();
            if (p == null) continue;
            var floor = tree.findBelow(new Point(p.x, p.y - 1));
            if (floor == null || floor.isWall() || floor.getX2() <= floor.getX1()) continue;
            int x = random.nextInt(floor.getX1(), floor.getX2() + 1);
            int y = floor.getY1() + (int) ((long) (x - floor.getX1()) * (floor.getY2() - floor.getY1())
                    / (floor.getX2() - floor.getX1()));
            if (x != (short)x || y != (short)y) continue;
            int type = VCoreRuneEffects.choose();
            if (type < 0) return null;
            return new Spawn(type, x, y);
        }
        return null;
    }

    public static void handle(Character chr, Request request) {
        Actor a = Actor.capture(chr);
        long now = System.currentTimeMillis();
        int blocked = check(a);
        var mobs = new ArrayList<Monster>();
        Spawn spawn = null;
        if (blocked == 0 && request != null && request.valid() && request.mapId == a.mapId) {
            if (request.op == SYNC || request.op == BEGIN || (request.op == STEP && request.index == 3 && LIVE.currentType(a.map) == 3)) {
                blocked = eligible(a, mobs);
                if (request.op == SYNC && (blocked == 0 || blocked == LEVEL) && LIVE.needsStone(a.map, now)) {
                    spawn = place(a.map, mobs);
                    if (spawn == null) blocked = UNAVAILABLE;
                }
            }
            if (blocked == 0 && (request.op == BEGIN || request.op == STEP)) {
                int type = LIVE.currentType(a.map);
                if (type != NONE && !VCoreRuneEffects.ready(type)) blocked = UNAVAILABLE;
            }
        }
        // 读取地图快照时不持有引擎锁。再次核对位置和会话，迟到请求不会在新地图发奖。
        Actor current = Actor.capture(chr);
        if (current.client != a.client || current.map != a.map || check(current) != 0) blocked = SESSION;
        Reply reply = LIVE.advance(current, request, blocked, spawn, System.currentTimeMillis());
        if (reply.op == WON) {
            VCoreRuneEffects.activate(chr, a.map, reply.type, new Point(reply.x, reply.y));
            VCoreSpecial.rune(chr);
            a.map.broadcastPacket(chr, VCoreRunePacket.encode(reply.broadcast(a.id)));
            respawn(a.map, reply.stone);
        } else if (reply.op == BEGIN && reply.step == 0 && LIVE.reserveTimeout(current, reply.attempt)) {
            timeout(current, reply.attempt, reply.remaining);
        }
        chr.sendPacket(VCoreRunePacket.encode(reply));
    }

    private static void timeout(Actor actor, int attempt, long millis) {
        TimerManager.getInstance().schedule(() -> {
            var result = LIVE.timeout(actor, attempt, System.currentTimeMillis());
            if (result != null && actor.chr.getMap() == actor.map && actor.chr.getClient() == actor.client)
                actor.chr.sendPacket(VCoreRunePacket.encode(result));
        }, Math.max(1, millis));
    }

    private static void respawn(MapleMap map, int serial) {
        var ref = new WeakReference<>(map);
        TimerManager.getInstance().schedule(() -> {
            var field = ref.get();
            if (field == null || !LIVE.canRespawn(field, serial, System.currentTimeMillis())) return;
            for (var player : field.getAllPlayers()) {
                if (player.getMap() == field && player.isLoggedInWorld())
                    handle(player, new Request(0, field.getId(), 0, 0, 0, 0));
            }
        }, RESPAWN);
    }

    private static final class Pending {
        final WeakReference<Character> owner;
        final WeakReference<Client> client;
        final Stone stone;
        final int pattern, id;
        final long started;
        int step;
        boolean scheduled;
        Pending(Actor actor, Stone stone, int pattern, int id, long now) {
            owner = new WeakReference<>(actor.chr);
            client = new WeakReference<>(actor.client);
            this.stone = stone;
            this.pattern = pattern;
            this.id = id;
            started = now;
        }
        boolean current(Actor a, Stone existing) {
            return owner.get() == a.chr && client.get() == a.client && existing == stone;
        }
    }

    private static final class Reward {
        final int type;
        final long when;
        final WeakReference<Character> owner;
        long effectEnd;
        Reward(Actor a, int type, long now) {
            this.type = type;
            when = now;
            owner = new WeakReference<>(a.chr);
            effectEnd = now + VCoreRuneEffects.duration(type);
        }
    }

    static final class Engine {
        private final Map<MapleMap, Stone> fields = new WeakHashMap<>();
        private final Map<Integer, Pending> challenges = new HashMap<>();
        private final Map<Integer, Reward> rewarded = new HashMap<>();
        private final Map<Character, Integer> previous = new WeakHashMap<>();
        private final IntSupplier roll;
        private int serial;

        Engine(IntSupplier roll) { this.roll = roll; }

        private int next() { serial = serial == Integer.MAX_VALUE ? 1 : serial + 1; return serial; }
        synchronized int bonus(int id, long now) {
            Reward used = rewarded.get(id);
            return used != null && now >= used.when && now - used.when < BUFF ? (used.type == 8 ? 200 : 100) : 0;
        }
        synchronized boolean skillActive(int id, long now) {
            Reward used = rewarded.get(id);
            return used != null && used.type == 4 && now >= used.when && now < used.effectEnd;
        }
        synchronized boolean needsStone(MapleMap map, long now) {
            var stone = fields.get(map);
            return stone == null || stone.nextSpawn > 0 && now >= stone.nextSpawn;
        }
        synchronized boolean canRespawn(MapleMap map, int id, long now) {
            var stone = fields.get(map);
            return stone != null && stone.serial == id && stone.nextSpawn > 0 && now >= stone.nextSpawn;
        }
        synchronized int currentType(MapleMap map) {
            var stone = fields.get(map);
            return stone == null || stone.nextSpawn > 0 ? NONE : stone.spawn.type;
        }
        synchronized void cancel(Character chr) {
            var p = challenges.get(chr.getId());
            if (p != null && p.owner.get() == chr) challenges.remove(chr.getId());
        }
        synchronized void leave(Character chr) {
            cancel(chr);
            var r = rewarded.get(chr.getId());
            if (r != null && r.owner.get() == chr) r.effectEnd = 0;
        }

        private static int left(long end, long now) {
            return (int) Math.max(0, Math.min(Integer.MAX_VALUE, end - now));
        }

        private Reply reply(Actor a, int op, int reason, Stone stone, Pending p, long now) {
            boolean show = stone != null && (stone.nextSpawn == 0 || op == WON);
            boolean puzzle = p != null && (op == BEGIN || op == STEP);
            Reward r = rewarded.get(a.id);
            int cooldown = r == null ? 0 : left(r.when + COOLDOWN, now);
            int buff = r == null ? 0 : left(r.when + BUFF, now);
            int remain = puzzle ? left(p.started + TIMEOUT, now) : stone == null ? 0 : left(stone.nextSpawn, now);
            return new Reply(op, a.mapId, show ? stone.serial : 0, p == null ? 0 : p.id, show ? stone.spawn.type : NONE,
                    show ? stone.spawn.x : 0, show ? stone.spawn.y : 0, puzzle || op == WON ? p.step : 0,
                    puzzle ? PUZZLES[p.pattern] : "0000", remain, cooldown, buff, buff > 0 ? r.type : NONE, reason,
                    r == null ? 0 : left(r.effectEnd, now));
        }

        synchronized boolean reserveTimeout(Actor a, int attempt) {
            var p = challenges.get(a.id);
            if (p == null || p.id != attempt || p.scheduled || !p.current(a, fields.get(a.map))) return false;
            p.scheduled = true;
            return true;
        }

        synchronized Reply timeout(Actor a, int attempt, long now) {
            Pending p = challenges.get(a.id);
            if (p == null || p.id != attempt || p.owner.get() != a.chr || now - p.started < TIMEOUT) return null;
            challenges.remove(a.id);
            return reply(a, CLOSE, EXPIRED, fields.get(a.map), p, now);
        }

        synchronized Reply advance(Actor a, Request q, int blocked, Spawn candidate, long now) {
            Stone stone = fields.get(a.map);
            Pending p = challenges.get(a.id);
            if (q == null || !q.valid()) return reply(a, REJECT, INVALID, stone, null, now);
            if (q.mapId != a.mapId) return reply(a, REJECT, CHANGED, stone, null, now);
            if (blocked != 0 && !(blocked == LEVEL && q.op == SYNC)) {
                if (p != null && p.owner.get() == a.chr) challenges.remove(a.id);
                return reply(a, q.op == SYNC ? SYNC : REJECT, blocked, blocked == LEVEL ? stone : null, null, now);
            }
            if (q.op == SYNC || q.op == BEGIN) {
                challenges.values().removeIf(c -> now - c.started >= 2 * TIMEOUT || c.owner.get() == null);
                rewarded.values().removeIf(r -> now - r.when >= COOLDOWN);
                if (candidate != null && needsStone(a.map, now)) {
                    stone = new Stone(next(), candidate, 0);
                    fields.put(a.map, stone);
                }
            }
            if (p != null && (!p.current(a, stone) || now < p.started || now - p.started >= TIMEOUT)) {
                if (p.owner.get() == a.chr) challenges.remove(a.id);
                if (q.op >= STEP) return reply(a, CLOSE, p.current(a, stone) ? EXPIRED : CHANGED, stone, p, now);
                p = null;
            }
            if (q.op == SYNC) return reply(a, p != null ? BEGIN : SYNC, 0, stone, p, now);
            if (stone == null || stone.nextSpawn > 0 || stone.serial != q.stone)
                return reply(a, REJECT, stone == null || stone.nextSpawn > 0 ? MISSING : CHANGED, stone, null, now);
            Reward old = rewarded.get(a.id);
            if (old != null && now - old.when < COOLDOWN) return reply(a, REJECT, COOLING, stone, null, now);
            if (q.op != BEGIN && (p == null || p.id != q.attempt))
                return reply(a, REJECT, CHANGED, stone, null, now);
            if (q.op == 3) {
                challenges.remove(a.id);
                return reply(a, CLOSE, CANCEL, stone, p, now);
            }
            if (Math.abs((long) a.x - stone.spawn.x) > DISTANCE || Math.abs((long) a.y - stone.spawn.y) > DISTANCE) {
                challenges.remove(a.id);
                return reply(a, REJECT, FAR, stone, p, now);
            }
            if (q.op == BEGIN) {
                if (p == null) {
                    int chosen = roll.getAsInt();
                    if (previous.getOrDefault(a.chr, -1) == chosen) chosen = (chosen + 1) % PUZZLES.length;
                    previous.put(a.chr, chosen);
                    p = new Pending(a, stone, chosen, next(), now);
                    challenges.put(a.id, p);
                }
                return reply(a, BEGIN, 0, stone, p, now);
            }
            if (q.index != p.step || q.direction != PUZZLES[p.pattern].charAt(p.step) - '0') {
                challenges.remove(a.id);
                return reply(a, CLOSE, WRONG, stone, p, now);
            }
            if (++p.step < 4) return reply(a, STEP, 0, stone, p, now);
            Stone consumed = stone;
            challenges.values().removeIf(other -> other.stone == consumed);
            fields.put(a.map, new Stone(stone.serial, stone.spawn, now + RESPAWN));
            rewarded.put(a.id, new Reward(a, stone.spawn.type, now));
            return reply(a, WON, 0, fields.get(a.map), p, now);
        }
    }
}
