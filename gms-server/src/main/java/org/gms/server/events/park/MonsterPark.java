package org.gms.server.events.park;

import org.gms.client.Character;
import org.gms.manager.ServerManager;
import org.gms.net.server.channel.Channel;
import org.gms.net.server.world.Party;
import org.gms.scripting.event.EventInstanceManager;
import org.gms.scripting.event.EventManager;
import org.gms.server.ItemInformationProvider;
import org.gms.server.TimerManager;
import org.gms.server.artisan.ArtisanBossMatch;
import org.gms.server.life.Monster;
import org.gms.server.maps.MapleMap;
import org.gms.server.maps.Portal;
import org.gms.util.PacketCreator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntPredicate;
import java.util.function.Supplier;

import static org.gms.server.events.park.ParkCourse.*;

/** No script-supplied map, party member or reward is trusted as proof of progress. */
public final class MonsterPark {
    private static final Logger log = LoggerFactory.getLogger(MonsterPark.class);
    private static final String KEY = "xy083.park.run";
    private static final MonsterPark LIVE = new MonsterPark(
            () -> ServerManager.getApplicationContext().getBeanProvider(ParkSettlement.class).getIfUnique(),
            item -> ItemInformationProvider.getInstance().itemExists(item));

    private final Supplier<ParkSettlement> settlement;
    private final IntPredicate itemExists;
    private final Set<Integer> reserved = new HashSet<>();

    MonsterPark(Supplier<ParkSettlement> settlement, IntPredicate itemExists) {
        this.settlement = settlement;
        this.itemExists = itemExists;
    }

    public static String status(Character player, int course) {
        return LIVE.admit(player, course, false);
    }

    public static String start(Character player, int course) {
        return LIVE.admit(player, course, true);
    }

    public static String claim(Character player) {
        try {
            ParkSettlement rewards = LIVE.settlement.get();
            if (rewards != null && player != null) return LIVE.deliver(rewards, player, null);
        } catch (RuntimeException ignored) {
            return "UNAVAILABLE";
        }
        return "UNAVAILABLE";
    }

    private String deliver(ParkSettlement rewards, Character player, UUID runId) {
        var member = List.of(player);
        if (!hold(member)) return "BUSY";
        try {
            return rewards.claim(player, runId);
        } finally {
            release(member);
        }
    }

    void afterReturn(ParkSettlement rewards, Character player, UUID runId, int retries) {
        try {
            if (!player.isLoggedInWorld() || player.getMapId() != LOBBY || player.getEventInstance() != null) return;
            // Only PlayerMapTransitionHandler clears this flag, after the client's SET_FIELD ack.
            if (player.isChangingMaps()) {
                if (retries > 0) TimerManager.getInstance().schedule(
                        () -> afterReturn(rewards, player, runId, retries - 1), 500L);
                return;
            }
            deliver(rewards, player, runId);
        } catch (RuntimeException ignored) {
            // No implicit retry after a delivery attempt. The lobby desk checks the durable receipt.
        }
    }

    /** Lobby preview must show a closed route even before the visitor forms a party. */
    public static String availability(int course) {
        if (!offered(course)) return "FIELD";
        try {
            if (!LIVE.boxesAvailable()) return "BOX";
            ParkSettlement policy = LIVE.settlement.get();
            return policy != null && policy.supports(course) ? "READY" : "CONTRACT";
        } catch (RuntimeException ignored) {
            return "UNAVAILABLE";
        }
    }

    private boolean boxesAvailable() {
        for (int i = 0; i < 7; i++) if (!itemExists.test(FIRST_BOX + i)) return false;
        return true;
    }

    private synchronized boolean hold(List<Character> roster) {
        for (Character p : roster) if (reserved.contains(p.getAccountId())) return false;
        for (Character p : roster) reserved.add(p.getAccountId());
        return true;
    }

    private synchronized void release(List<Character> roster) {
        for (Character p : roster) reserved.remove(p.getAccountId());
    }

    private static boolean valid(Character p, Channel ch, Party party, MapleMap field, EventInstanceManager eim) {
        if (p == null || p.getId() <= 0 || p.getAccountId() <= 0 || p.getClient() == null
                || !p.isAlive() || !p.isLoggedInWorld() || p.isChangingMaps() || !p.getClient().isSessionActive()
                || p.getClient().getPlayer() != p || p.getClient().getChannelServer() != ch
                || ch.getPlayerStorage().getCharacterById(p.getId()) != p || p.getMap() != field
                || p.getMapId() != field.getId() || p.getParty() != party || p.getEventInstance() != eim
                || p.channelActivity() != null || p.getTrade() != null || p.getPartyQuest() != null
                || p.getMonsterCarnival() != null || p.getAriantColiseum() != null
                || ArtisanBossMatch.reserved(p)) return false;
        var member = party.getMemberById(p.getId());
        return member != null && member.getPlayer() == p && member.isOnline()
                && ch.getExpeditions().stream().noneMatch(exp -> exp.contains(p));
    }

    private static boolean available(Portal portal) {
        return portal != null && portal.getPortalStatus() && portal.getPosition() != null;
    }

    String admit(Character leader, int course, boolean begin) {
        try {
            if (!offered(course) || leader == null || leader.getMapId() != LOBBY || leader.getClient() == null)
                return "FIELD";
            Party party = leader.getParty();
            if (party == null || party.getLeaderId() != leader.getId()) return "LEADER";
            MapleMap lobby = leader.getMap();
            Channel channel = leader.getClient().getChannelServer();
            if (channel == null || lobby == null || lobby.getEventInstance() != null
                    || channel.getMapFactory().getMap(LOBBY) != lobby || !available(lobby.getPortal(1)))
                return "FIELD";
            var roster = new ArrayList<Character>();
            Set<Integer> accounts = new HashSet<>();
            for (var slot : party.getMembers()) {
                Character member = slot.getPlayer();
                if (!valid(member, channel, party, lobby, null) || !accounts.add(member.getAccountId())
                        || (begin && member.getClient().getCM() != null)) return "PARTY";
                if (!validLevel(member.getLevel())) return "LEVEL";
                roster.add(member);
            }
            if (!roster.contains(leader) || roster.size() > 6) return "PARTY";
            if (!boxesAvailable()) return "BOX";
            ParkSettlement rewards = settlement.get();
            if (rewards == null || !rewards.supports(course)) return "CONTRACT";
            LocalDate today = today();
            for (Character member : roster) {
                int cleared = rewards.completed(member.getAccountId(), today);
                if (cleared < 0) return "CONTRACT";
                if (cleared >= DAILY) return "LIMIT";
                if (rewards.pending(member)) return "PENDING";
            }
            EventManager manager = leader.getClient().getEventManager("MonsterPark");
            if (manager == null || !"MonsterPark".equals(manager.getName())
                    || manager.getChannelServer() != channel) return "FIELD";
            if (!begin) return "READY";
            if (!hold(roster)) return "BUSY";
            Run run = new Run(this, channel, leader, party, List.copyOf(roster), lobby, course, rewards);
            boolean started = false;
            try {
                synchronized (manager) {
                    for (int slot = 0; slot < SLOTS; ++slot) {
                        int first = course + slot;
                        String id = "MonsterPark" + first;
                        if (manager.getInstance(id) != null) continue;
                        run.first = first;
                        run.event = manager.newInstance(id);
                        break;
                    }
                }
                if (run.event == null) return "BUSY";
                run.event.setObjectProperty(KEY, run);
                started = run.open();
                return started ? "STARTED" : "FIELD";
            } finally {
                if (!started) run.abort(null);
            }
        } catch (Exception ex) {
            log.warn("Monster Park admission failed for course {}", course, ex);
            return "UNAVAILABLE";
        }
    }

    private static Run run(EventInstanceManager event) {
        if (event == null) return null;
        Object value = event.getObjectProperty(KEY);
        return value instanceof Run r && r.event == event ? r : null;
    }

    public static void killed(EventInstanceManager event, Monster mob, boolean credited) {
        Run r = run(event);
        if (r != null && credited && mob != null && !mob.isAlive()) r.killed(mob);
    }

    public static String advance(Character p, Portal exit, boolean last) {
        Run r = run(p.getEventInstance());
        if (r == null) return "OUTSIDE";
        try {
            return r.next(p, exit, last);
        } catch (RuntimeException error) {
            log.warn("Monster Park failed to advance {}", r.id, error);
            r.abort(null);
            return "UNAVAILABLE";
        }
    }

    /** For a real onUserEnter callback; an unrelated teleport gets no instance rights. */
    public static int stage(Character p) {
        Run r = run(p.getEventInstance());
        return r != null && r.members.contains(p) && p.getMap() == r.maps[r.stage] ? r.stage + 1 : 0;
    }

    /** The initial map load is synchronous. First entry never queues another spawn wave. */
    public static boolean firstEntry(Character p) {
        Run r = run(p.getEventInstance());
        if (r == null || !r.members.contains(p) || p.getMap() != r.maps[r.stage]) return false;
        synchronized (r) {
            if (r.closed || !r.moving || p.getMap() != r.maps[r.stage]) return false;
            r.entry = r.stage;
            return true;
        }
    }

    static boolean authorized(ParkSettlement.Completion result) {
        if (result.roster().isEmpty()) return false;
        Run r = run(result.roster().getFirst().getEventInstance());
        if (r == null || r.receipt != result || !isFinal(r.stage) || r.entry != r.stage
                || r.closed || r.event.getTimeLeft() <= 0 || r.event.isEventDisposed()) return false;
        var here = r.maps[r.stage];
        return r.intact(here, r.event) && r.rewards.waveCleared(r.course, r.stage, here);
    }

    public static void changed(EventInstanceManager event, Character p, int target) {
        Run r = run(event);
        if (r != null && r.members.contains(p) && target != r.first + r.stage * 100) r.abort(p);
    }

    public static void end(EventInstanceManager event, Character skip) {
        Run r = run(event);
        if (r != null && (skip == null || r.members.contains(skip))) r.abort(skip);
    }

    public static void disposed(EventInstanceManager event) {
        Run r = run(event);
        if (r != null) r.release();
    }

    public static boolean exit(Character p) {
        if (p == null || !isField(p.getMapId()) || p.getClient() == null || p.isChangingMaps()) return false;
        Run r = run(p.getEventInstance());
        if (r != null && r.members.contains(p) && p.getMap() == r.maps[r.stage]) {
            r.abort(null);
        } else {
            // Recovery for a stranded character on a non-instance template only.
            if (p.getEventInstance() != null || p.getMap().getEventInstance() != null
                    || p.channelActivity() != null || p.getTrade() != null || !p.isAlive()) return false;
            MapleMap lobby = p.getClient().getChannelServer().getMapFactory().getMap(LOBBY);
            if (lobby == null || lobby.getId() != LOBBY || !available(lobby.getPortal(1))) return false;
            p.changeMap(lobby, lobby.getPortal(1));
        }
        return p.getMapId() == LOBBY;
    }

    private static final class Run {
        final MonsterPark park;
        final UUID id = UUID.randomUUID();
        final Channel channel;
        final Character leader;
        final Party party;
        final List<Character> members;
        final MapleMap lobby;
        final int course;
        final ParkSettlement rewards;
        final MapleMap[] maps = new MapleMap[STAGES];
        final Set<Monster> pending = Collections.newSetFromMap(new IdentityHashMap<>());
        EventInstanceManager event;
        int first;
        volatile int stage;
        private boolean moving = true, settling, released;
        private volatile boolean closed;
        private volatile int entry = -1;
        private volatile ParkSettlement.Completion receipt;

        Run(MonsterPark park, Channel channel, Character leader, Party party, List<Character> members,
            MapleMap lobby, int course, ParkSettlement rewards) {
            this.park = park;
            this.channel = channel;
            this.leader = leader;
            this.party = party;
            this.members = members;
            this.lobby = lobby;
            this.course = course;
            this.rewards = rewards;
        }

        boolean open() {
            // Validate the whole chain before the first player leaves. Local maps
            // have real ids, not the positional indices used by 197 scripts.
            for (int i = 0; i < STAGES; ++i) {
                int field = first + 100 * i;
                MapleMap map = event.getMapInstance(field);
                if (map == null || map.getId() != field || map.getEventInstance() != event
                        || !available(map.getPortal(0))) return false;
                Portal out = map.getPortal(isFinal(i) ? "final00" : "next00");
                if (!available(out) || !(isFinal(i) ? "mPark_final" : "mPark_nextStage").equals(out.getScriptName()))
                    return false;
                map.allowSummonState(false);
                Set<Integer> present = new HashSet<>();
                for (Monster mob : map.getAllMonsters()) if (mob.isAlive()) present.add(mob.getId());
                if (!present.containsAll(expected(course, i)) || !rewards.waveReady(course, i, map)) return false;
                maps[i] = map;
            }
            if (!intact(lobby, null)) return false;
            event.setLeader(leader);
            for (Character p : members) {
                if (!valid(p, channel, party, lobby, null)) return false;
                event.registerPlayer(p, false);
                if (p.getEventInstance() != event || event.getPlayerById(p.getId()) != p) return false;
            }
            event.startEvent();
            if (!move(0)) return false;
            event.startEventTimer(DURATION_MS);
            synchronized (this) {
                if (closed) return false;
                moving = false;
            }
            return true;
        }

        boolean intact(MapleMap map, EventInstanceManager expected) {
            return party.getLeaderId() == leader.getId() && party.getMembers().size() == members.size()
                    && members.stream().allMatch(p -> valid(p, channel, party, map, expected)
                        && (expected == null || expected.getPlayerById(p.getId()) == p));
        }

        boolean move(int index) {
            MapleMap destination = maps[index];
            if (!available(destination.getPortal(0)) || !rewards.waveReady(course, index, destination)) return false;
            var mobs = destination.getAllMonsters();
            synchronized (this) {
                if (closed || mobs.isEmpty()) return false;
                stage = index;
                pending.clear();
                var present = new HashSet<Integer>();
                for (Monster mob : mobs) {
                    if (!mob.isAlive() || mob.getMap() != destination) return false;
                    pending.add(mob);
                    present.add(mob.getId());
                }
                if (!present.containsAll(expected(course, index))) return false;
            }
            for (Character p : members) {
                if (p.getEventInstance() != event) return false;
                p.changeMap(destination, destination.getPortal(0));
                if (p.getMap() != destination || p.getEventInstance() != event) return false;
                if (index > 0 && event.getTimeLeft() > 0)
                    p.sendPacket(PacketCreator.getClock((int) ((event.getTimeLeft()+999) / 1000)));
            }
            return entry == index;
        }

        synchronized void killed(Monster mob) {
            if (!closed && mob.getMap() == maps[stage]) pending.remove(mob);
        }

        String next(Character p, Portal gate, boolean last) {
            MapleMap here = maps[stage];
            if (!members.contains(p) || p.getMap() != here || !available(gate)
                    || here.getPortal(last ? "final00" : "next00") != gate
                    || here.getPortal(gate.getId()) != gate || last != isFinal(stage)
                    || !(last ? "mPark_final" : "mPark_nextStage").equals(gate.getScriptName())) return "OUTSIDE";
            synchronized (this) {
                if (closed || settling || moving || maps[stage] != here) return "BUSY";
                if (!pending.isEmpty()) return "MONSTERS";
                moving = true;
            }
            if (!here.getAllMonsters().isEmpty() || !rewards.waveCleared(course, stage, here)) {
                synchronized (this) { moving = false; }
                return "MONSTERS";
            }
            if (!intact(here, event) || event.getTimeLeft() <= 0) {
                abort(null);
                return "PARTY";
            }
            if (last) {
                LocalDate today = today();
                synchronized (this) {
                    if (closed) return "BUSY";
                    settling = true;
                }
                boolean cleared;
                try {
                    receipt = new ParkSettlement.Completion(id, course, today, DAILY, box(today), BOX_COUNT, members);
                    cleared = rewards.complete(receipt);
                } finally {
                    receipt = null;
                    synchronized (this) { settling = false; }
                    abort(null);
                }
                if (!cleared) return "REJECTED";
                for (Character player : members) park.afterReturn(rewards, player, id, 10);
                return "CLEARED";
            }
            if (!move(stage + 1)) {
                abort(null);
                return "FIELD";
            }
            synchronized (this) {
                if (closed) return "BUSY";
                moving = false;
            }
            return "MOVED";
        }

        synchronized void release() {
            closed = true;
            if (!released) {
                released = true;
                park.release(members);
            }
        }

        void abort(Character skip) {
            synchronized (this) {
                if (closed || settling) return;
                closed = true;
            }
            if (event == null) { release(); return; }
            try {
                for (Character p : members) {
                    if (p.getEventInstance() != event) continue;
                    try {
                        // Unregister first. getWarpMap otherwise creates a private
                        // copy of the lobby, stranding the team on a ghost map.
                        event.unregisterPlayer(p);
                        if (p != skip && p.getEventInstance() == null && p.isLoggedInWorld() && p.isAlive()
                                && isField(p.getMapId()) && p.getClient().getChannelServer() == channel)
                            p.changeMap(lobby, lobby.getPortal(1));
                    } catch (RuntimeException failure) {
                        log.warn("Monster Park exit failed for {}", p.getId(), failure);
                    }
                }
            } finally {
                try { event.dispose(); }
                finally { release(); }
            }
        }
    }
}
