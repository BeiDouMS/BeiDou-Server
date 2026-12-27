/*
    This file is part of the OdinMS Maple Story Server
    Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
               Matthias Butz <matze@odinms.de>
               Jan Christian Meyer <vimes@odinms.de>

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as
    published by the Free Software Foundation version 3 as published by
    the Free Software Foundation. You may not use, modify or distribute
    this program under any other version of the GNU Affero General Public
    License.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/

package org.gms.server.events.gm;

/**
 * @author kevintjuh93
 */
import org.gms.client.Character;
import org.gms.constants.id.MapId;
import org.gms.net.server.channel.Channel;
import org.gms.server.TimerManager;
import org.gms.server.maps.MapleMap;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadLocalRandom;

/** 频道发布的场次。报名表与开赛/结算分锁，不持报名表锁调用地图、背包或匹配服务。 */
public class Event {
    public enum Phase { OPEN, PLAYING, ENDED }
    private enum Award { NONE, WINNER, TAKEN }

    private static final class Seat {
        final Character player;
        final int originalTeam;
        int origin;
        final int team;
        boolean arrived;
        boolean eliminated;
        Award award = Award.NONE;

        Seat(Character player, int team) {
            this.player = player;
            this.team = team;
            this.originalTeam = player == null ? -1 : player.getTeam();
            this.origin = player == null ? -1 : player.getMapId();
        }
    }

    private final int mapid;
    private final String location;
    private final int capacity;
    private final Map<Integer, Seat> seats = new HashMap<>();
    private volatile Phase phase = Phase.OPEN;
    final Object lifecycle = new Object();
    private ScheduledFuture<?> alarm;
    private MapleMap field;
    private Channel channel;
    private Runnable cleanup;
    private final int[] ola = new int[3];

    public Event(int mapid, int limit) {
        this(mapid, limit, null);
    }

    Event(int mapid, int limit, String name) {
        this.mapid = mapid;
        this.location = name == null || name.isBlank() ? String.valueOf(mapid) : name + " (" + mapid + ")";
        this.capacity = Math.max(0, limit);
        if (mapid == MapId.EVENT_OLA_OLA_0) {
            int[] counts = {5, 8, 16};
            for (int i = 0; i < ola.length; i++) ola[i] = ThreadLocalRandom.current().nextInt(counts[i]);
        }
    }

    public int getMapId() { return mapid; }
    String location() { return location; }
    public int capacity() { return capacity; }
    public Phase phase() { return phase; }
    public synchronized int getLimit() { return capacity - seats.size(); }
    public synchronized boolean contains(int id) { return seats.containsKey(id); }

    public boolean includes(int id) {
        return id == mapid
                || (phase != Phase.OPEN && (id == MapId.EVENT_WINNER || id == MapId.EVENT_EXIT))
                || (mapid == MapId.EVENT_SNOWBALL_ENTRANCE && id == MapId.EVENT_SNOWBALL)
                || (mapid == MapId.EVENT_FIND_THE_JEWEL && id >= mapid && id <= 109010403)
                || (mapid == MapId.EVENT_PHYSICAL_FITNESS && MapId.isPhysicalFitness(id))
                || (MapId.isOlaOla(mapid) && MapId.isOlaOla(id) && id / 100 == mapid / 100);
    }

    boolean teamGame() {
        return mapid == MapId.EVENT_COCONUT_HARVEST || mapid == MapId.EVENT_SNOWBALL
                || mapid == MapId.EVENT_SNOWBALL_ENTRANCE;
    }

    public synchronized int reserve(int id) {
        if (phase != Phase.OPEN || id <= 0 || getLimit() <= 0 || seats.containsKey(id)) return -1;
        seats.put(id, new Seat(null, -1));
        return getLimit();
    }

    synchronized boolean reserve(Character player) {
        int id = player.getId();
        if (phase != Phase.OPEN || id <= 0 || getLimit() <= 0 || seats.containsKey(id)) return false;
        int balance = 0;
        if (teamGame()) for (Seat seat : seats.values()) balance += seat.team == 0 ? 1 : -1;
        seats.put(id, new Seat(player, !teamGame() ? -1 : balance > 0 ? 1 : 0));
        return true;
    }

    synchronized int team(int id) { return seats.containsKey(id) ? seats.get(id).team : -1; }
    synchronized int origin(int id) { return seats.containsKey(id) ? seats.get(id).origin : -1; }

    synchronized void rememberOrigin(int id, int saved) {
        Seat seat = seats.get(id);
        if (seat != null && !seat.arrived && saved >= 0 && !includes(saved)) seat.origin = saved;
    }

    synchronized boolean arrive(Character player) {
        Seat seat = seats.get(player.getId());
        if (seat == null || seat.player != player || phase != Phase.OPEN) return false;
        seat.arrived = true;
        return true;
    }

    synchronized List<Character> players() {
        return seats.values().stream().filter(s -> s.arrived).map(s -> s.player).toList();
    }

    public boolean release(int id) {
        Seat seat;
        synchronized (this) { seat = seats.remove(id); }
        if (seat == null) return false;
        if (seat.player != null) clearRaceClock(seat.player);
        if (seat.player != null && seat.team >= 0 && seat.player.getTeam() == seat.team) {
            seat.player.setTeam(seat.originalTeam);
        }
        return true;
    }

    private void clearRaceClock(Character player) {
        if (MapId.isOlaOla(mapid)) {
            Ola clock = player.getOla();
            if (clock != null && clock.owner() == this) {
                clock.resetTimes();
                if (player.getOla() == clock) player.setOla(null);
            }
        }
        if (mapid == MapId.EVENT_PHYSICAL_FITNESS) {
            Fitness clock = player.getFitness();
            if (clock != null && clock.owner() == this) {
                clock.resetTimes();
                if (player.getFitness() == clock) player.setFitness(null);
            }
        }
    }

    int olaDoor(int stage) { return ola[stage]; }

    synchronized void eliminate(int id) {
        Seat seat = seats.get(id);
        if (seat != null) seat.eliminated = true;
    }

    private synchronized boolean racing(int id) {
        Seat seat = seats.get(id);
        return seat != null && seat.arrived && !seat.eliminated && seat.award == Award.NONE;
    }

    synchronized boolean begin(Channel channel, MapleMap field) {
        if (phase != Phase.OPEN || seats.isEmpty() || seats.values().stream().anyMatch(s -> !s.arrived)) return false;
        if (teamGame() && seats.values().stream().map(s -> s.team).distinct().count() != 2) return false;
        this.field = field;
        this.channel = channel;
        phase = Phase.PLAYING;
        return true;
    }

    public boolean competing(Character player) {
        return phase == Phase.PLAYING && player != null && player.channelActivity() == this
                && player.isAlive() && player.isLoggedInWorld() && includes(player.getMapId())
                && player.getMapId() != MapId.EVENT_WINNER && player.getMapId() != MapId.EVENT_EXIT
                && racing(player.getId());
    }

    synchronized boolean qualify(Character player) {
        Seat seat = seats.get(player.getId());
        if (phase != Phase.PLAYING || seat == null || seat.player != player || !racing(player.getId())) return false;
        seat.award = Award.WINNER;
        return true;
    }

    synchronized boolean take(Character player) {
        Seat seat = seats.get(player.getId());
        if (seat == null || seat.player != player || seat.award != Award.WINNER) return false;
        seat.award = Award.TAKEN;
        return true;
    }

    synchronized void undoTake(Character player) {
        Seat seat = seats.get(player.getId());
        if (seat != null && seat.player == player && seat.award == Award.TAKEN) seat.award = Award.WINNER;
    }

    synchronized boolean won(int id) {
        Seat seat = seats.get(id);
        return seat != null && seat.award == Award.WINNER;
    }

    void onStop(Runnable cleanup) { this.cleanup = cleanup; }

    /** 每场只有一个主时钟。旧回调必须同时匹配通道、场次和阶段。 */
    void later(long delay, Runnable action) {
        synchronized (lifecycle) {
            if (phase != Phase.PLAYING) return;
            if (alarm != null) alarm.cancel(false);
            alarm = TimerManager.getInstance().schedule(() -> {
                synchronized (lifecycle) {
                    if (phase != Phase.PLAYING || channel.getEvent() != this) return;
                    try {
                        action.run();
                    } catch (RuntimeException failure) {
                        ChannelEvents.failed(channel, this, failure);
                    }
                }
            }, delay);
        }
    }

    boolean close() {
        synchronized (lifecycle) {
            synchronized (this) {
                if (phase == Phase.ENDED) return false;
                phase = Phase.ENDED;
            }
            if (alarm != null) alarm.cancel(false);
            if (cleanup != null) cleanup.run();
            for (Character player : players()) clearRaceClock(player);
            if (field != null) {
                field.setEventStarted(false);
                if (field.getPortal("join00") != null) field.getPortal("join00").setPortalStatus(false);
            }
            return true;
        }
    }
}
