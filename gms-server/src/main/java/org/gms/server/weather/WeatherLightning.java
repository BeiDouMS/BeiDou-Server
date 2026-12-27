package org.gms.server.weather;

import org.gms.client.BuffStat;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.server.TimerManager;
import org.gms.server.maps.FootholdTree;
import org.gms.server.maps.MapleMap;

import java.awt.Point;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongSupplier;

/** 一个角色最多保留一次待落地预警。READY 仅声明客户端支持，不能指定落点和伤害。 */
public final class WeatherLightning {
    static final int WARNING = 0, IMPACT = 1, CANCEL = 2;
    static final long WARNING_MS = 1350;
    private static final long COOLDOWN_MS = 15_000;
    private static final AtomicInteger SERIAL = new AtomicInteger();
    private final AtomicInteger visit = new AtomicInteger();
    private final AtomicInteger pending = new AtomicInteger();
    private final LongSupplier clock;
    private final Delay delay;
    private long nextReady = Long.MIN_VALUE;

    @FunctionalInterface
    interface Delay {
        void schedule(Runnable task, long milliseconds);
    }

    private record Target(int mapId, int visit, int token, long warnedAt, int seq, int x, int y) {
    }

    public WeatherLightning() {
        this(() -> System.nanoTime() / 1_000_000L, (task, ms) -> TimerManager.getInstance().schedule(task, ms));
    }

    WeatherLightning(LongSupplier clock, Delay delay) {
        this.clock = clock;
        this.delay = delay;
    }

    public void leaveMap() {
        // 防止短时间往返同一个 MapleMap 实例时旧预警重新命中。
        visit.incrementAndGet();
    }

    static boolean enabled(int mapId, boolean town, int sky) {
        return sky == WeatherProfile.STORM.id() && !town && mapId > 0 && mapId / 1_000_000 != 230
                && mapId != 910000000 && mapId != 980000000 && WeatherMapVisibility.hasVisibleSky(mapId);
    }

    private static boolean connected(Client c, Character chr) {
        return c.isSessionActive() && c.isLoggedIn() && c.getPlayer() == chr
                && chr.getClient() == c && chr.isLoggedInWorld();
    }

    private static boolean eligible(Client c, Character chr, MapleMap map, int id) {
        return connected(c, chr) && !chr.isChangingMaps() && chr.getMap() == map && map.getId() == id
                && !chr.isHidden() && chr.getChair() < 0 && chr.isAlive()
                && enabled(id, map.isTown(), WeatherService.skyForMap(id));
    }

    private static boolean encodable(int n) {
        return n >= Short.MIN_VALUE && n <= Short.MAX_VALUE;
    }

    // getBuffedValue 会获取 effLock 和 chrLock。禁止从持有生命值写锁的 current 回调进入。
    private static boolean protectedByBuff(Character chr) {
        return chr.getBuffedValue(BuffStat.DARKSIGHT) != null
                || chr.getBuffedValue(BuffStat.DIVINE_BODY) != null;
    }

    private static int exposedGround(FootholdTree floors, Point pos) {
        if (floors == null || !encodable(pos.x) || !encodable(pos.y)) {
            return Integer.MAX_VALUE;
        }
        int top = floors.firstExposedY(pos.x);
        // 脚下应有露天平台。头顶更高一层、浮空或绳梯均不下发。
        return encodable(top) && top >= pos.y - 3 && top <= pos.y + 12 ? top : Integer.MAX_VALUE;
    }

    public synchronized void ready(Client c, Character chr, int id) {
        long now = clock.getAsLong();
        if (now < nextReady || pending.get() != 0) {
            return;
        }
        nextReady = now + 750; // 即使请求被拒绝，也限制昂贵的地形查询。
        int entered = visit.get();
        MapleMap map = chr.getMap();
        if (map == null || !eligible(c, chr, map, id) || map.getCharacterById(chr.getId()) != chr) {
            return;
        }
        int token = WeatherService.skyTokenForMap(id);
        Point pos = chr.getPosition();
        FootholdTree floors = map.getFootholds();
        int x = pos.x;
        int y = exposedGround(floors, pos);
        if (!encodable(y)) {
            return;
        }
        int seq = SERIAL.updateAndGet(n -> n == Integer.MAX_VALUE ? 1 : n + 1);
        if ((seq & 3) == 0) {
            int offset = (seq & 4) == 0 ? 12 : -12;
            int nearby = exposedGround(floors, new Point(x + offset, pos.y));
            if (encodable(nearby) && Math.abs(nearby - y) <= 4) {
                x += offset;
                y = nearby;
            }
        }
        if (visit.get() != entered || !eligible(c, chr, map, id) || protectedByBuff(chr)) {
            return;
        }
        Target mark = new Target(id, entered, token, now, seq, x, y);
        nextReady = now + COOLDOWN_MS;
        pending.set(seq);
        boolean scheduled = false;
        try {
            c.sendPacket(WeatherEffectPackets.lightning(id, seq, WARNING, x, y, 0));
            delay.schedule(() -> land(c, chr, map, mark), WARNING_MS);
            scheduled = true;
        } catch (RejectedExecutionException stopping) {
            if (connected(c, chr)) {
                c.sendPacket(WeatherEffectPackets.lightning(id, seq, CANCEL, x, y, 0));
            }
        } finally {
            if (!scheduled) {
                pending.compareAndSet(seq, 0);
            }
        }
    }

    private boolean current(Client c, Character chr, MapleMap map, Target mark) {
        return visit.get() == mark.visit() && eligible(c, chr, map, mark.mapId())
                && mark.token() == WeatherService.skyTokenForMap(mark.mapId())
                && clock.getAsLong() - mark.warnedAt() <= WARNING_MS + 1000;
    }

    private static boolean inRange(Point pos, Target mark) {
        return Math.abs((long) pos.x - mark.x()) <= 34 && Math.abs((long) pos.y - mark.y()) <= 28;
    }

    private void land(Client c, Character chr, MapleMap map, Target mark) {
        if (!pending.compareAndSet(mark.seq(), 0) || !connected(c, chr)) {
            return;
        }
        int damage = -1;
        if (current(c, chr, map, mark) && map.getCharacterById(chr.getId()) == chr) {
            Point pos = chr.getPosition();
            FootholdTree floors = map.getFootholds();
            if (floors != null && floors.firstExposedY(mark.x()) == mark.y() && !protectedByBuff(chr)) {
                damage = 0; // 落点固定。移出范围或躲到其他平台下方，仍播放落雷但不扣血。
                if (inRange(pos, mark) && encodable(exposedGround(floors, pos))) {
                    damage = chr.takeLightningDamage(() -> current(c, chr, map, mark)
                            && pos.equals(chr.getPosition()));
                }
            }
        }
        if (connected(c, chr)) {
            c.sendPacket(WeatherEffectPackets.lightning(mark.mapId(), mark.seq(), damage < 0 ? CANCEL : IMPACT,
                    mark.x(), mark.y(), Math.max(0, damage)));
        }
    }
}
