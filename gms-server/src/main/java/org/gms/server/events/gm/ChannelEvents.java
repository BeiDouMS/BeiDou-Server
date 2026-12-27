package org.gms.server.events.gm;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.constants.id.MapId;
import org.gms.net.server.channel.Channel;
import org.gms.server.artisan.ArtisanBossMatch;
import org.gms.server.maps.FieldLimit;
import org.gms.server.maps.MapleMap;
import org.gms.server.maps.Portal;
import org.gms.util.I18nUtil;
import org.gms.util.PacketCreator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Commands and the event NPCs share the same admission, return and settlement rules. */
public final class ChannelEvents {
    private static final Logger log = LoggerFactory.getLogger(ChannelEvents.class);
    private static final int PRIZE = 4031019;

    private ChannelEvents() {}

    static void tell(Character p, String key, Object... values) {
        p.dropMessage(5, I18nUtil.getMessage("ChannelEvent." + key, values));
    }

    private static boolean ready(Character p) {
        return p != null && p.isLoggedInWorld() && p.isAlive() && !p.isChangingMaps()
                && p.getMap() != null && p.getTrade() == null && p.getEventInstance() == null;
    }

    private static boolean occupied(Character p, Channel channel) {
        return ArtisanBossMatch.reserved(p) || p.getPartyQuest() != null || p.getAriantColiseum() != null
                || p.getMonsterCarnival() != null || channel.getExpeditions().stream().anyMatch(e -> e.contains(p));
    }

    public static void status(Client c) {
        Character p = c.getPlayer();
        if (p == null) return;
        Event event = p.channelActivity();
        boolean attending = event != null;
        if (!attending) event = c.getChannelServer().getEvent();
        if (event == null) {
            p.dropMessage(5, I18nUtil.getMessage("JoinEventCommand.message4"));
            return;
        }
        String phase = event.phase() == Event.Phase.OPEN && event.getLimit() == 0 ? "FULL" : event.phase().name();
        tell(p, "status", c.getChannelServer().getId(), event.location(),
                I18nUtil.getMessage("ChannelEvent." + phase), event.capacity() - event.getLimit(), event.capacity());
        if (event.getMapId() == MapId.EVENT_FIND_THE_JEWEL) tell(p, "treasure");
        if (attending) tell(p, event.won(p.getId()) ? "winner" : "exit");
        else if (event.phase() == Event.Phase.OPEN && event.getLimit() > 0) tell(p, "join");
    }

    public static void join(Client c) {
        Character p = c.getPlayer();
        if (p == null) return;
        Channel channel = c.getChannelServer();
        Event event = channel.getEvent();
        if (p.channelActivity() != null || event != null && event.contains(p.getId())) {
            p.dropMessage(5, I18nUtil.getMessage("JoinEventCommand.message3"));
            status(c);
            return;
        }
        if (event == null || event.phase() != Event.Phase.OPEN) {
            status(c);
            return;
        }
        if (!ready(p) || c.getCM() != null || p.getMap().isEventMap() || event.includes(p.getMapId())
                || p.getMapId() == MapId.EVENT_WINNER || p.getMapId() == MapId.EVENT_EXIT
                || FieldLimit.CANNOTMIGRATE.check(p.getMap().getFieldLimit())) {
            p.dropMessage(5, I18nUtil.getMessage("JoinEventCommand.message5"));
            return;
        }
        if (occupied(p, channel)) {
            tell(p, "boss");
            return;
        }
        if (!event.reserve(p)) {
            status(c);
            return;
        }
        if (!p.enterChannelActivity(event)) {
            event.release(p.getId());
            return;
        }
        boolean saved = false;
        try {
            if (occupied(p, channel)) {
                tell(p, "boss");
                return;
            }
            if (channel.getEvent() != event || event.phase() != Event.Phase.OPEN
                    || !ready(p) || p.channelActivity() != event || c.getChannelServer() != channel) return;
            p.saveLocation("EVENT");
            saved = true;
            event.rememberOrigin(p.getId(), p.peekSavedLocation("EVENT"));
            if (event.teamGame()) p.setTeam(event.team(p.getId()));
            p.changeMap(event.getMapId());
        } catch (RuntimeException failure) {
            log.warn("Event transfer failed for {}", p.getId(), failure);
        } finally {
            if (!saved || p.getMapId() != event.getMapId()) {
                p.exitChannelActivity(event);
                if (saved) {
                    p.getSavedLocation("EVENT");
                    tell(p, "failed");
                }
            } else if (p.channelActivity() == event) {
                if (channel.getEvent() != event || !event.arrive(p)) {
                    leave(c);
                } else {
                    if (event.getMapId() == MapId.EVENT_FIND_THE_JEWEL) tell(p, "treasure");
                    tell(p, "exit");
                }
            }
        }
    }

    public static void leave(Client c) {
        leave(c, false);
    }

    public static void leave(Client c, boolean forfeit) {
        Character p = c.getPlayer();
        if (p == null) return;
        Event event = p.channelActivity();
        if (event == null && ready(p) && c.getCM() == null
                && (p.getMapId() == MapId.EVENT_EXIT || p.getMapId() == MapId.EVENT_WINNER)) {
            // Reconnected characters have no live ticket. Never trust an unrelated saved EVENT destination.
            p.changeMap(MapId.LITH_HARBOUR);
            return;
        }
        if (event == null || !event.includes(p.getMapId()) || !event.contains(p.getId())) {
            p.dropMessage(5, I18nUtil.getMessage("LeaveEventCommand.message2"));
            return;
        }
        if (!forfeit && event.won(p.getId())) {
            tell(p, "winner");
            return;
        }
        returnHome(p, event, c.getCM() == null);
    }

    private static void returnHome(Character p, Event event, boolean available) {
        if (p.channelActivity() != event || !event.contains(p.getId()) || !event.includes(p.getMapId())) return;
        int destination = event.origin(p.getId());
        if (!available || !ready(p) || destination < 0 || event.includes(destination)) {
            tell(p, "retry");
            return;
        }
        try {
            p.changeMap(destination);
        } catch (RuntimeException failure) {
            log.warn("Event return failed for {}", p.getId(), failure);
        }
        if (p.getMapId() != destination) {
            tell(p, "retry");
            return;
        }
        if (p.peekSavedLocation("EVENT") == destination) p.getSavedLocation("EVENT");
        p.exitChannelActivity(event);
    }

    public static void claim(Client c) {
        Character p = c.getPlayer();
        if (p == null) return;
        Event event = p.channelActivity();
        if (!ready(p) || c.getCM() != null || event == null
                || (p.getMapId() != MapId.EVENT_WINNER && event.phase() != Event.Phase.ENDED)
                || !event.take(p)) {
            tell(p, "denied");
            return;
        }
        boolean granted = false;
        try {
            if (!p.haveItem(PRIZE)) granted = InventoryManipulator.addDefaultGrant(c, PRIZE, (short) 1);
        } catch (RuntimeException failure) {
            log.warn("Event prize failed for {}", p.getId(), failure);
            granted = p.haveItem(PRIZE);
        }
        if (!granted) {
            event.undoTake(p);
            tell(p, "full");
            return;
        }
        c.sendPacket(PacketCreator.getShowItemGain(PRIZE, (short) 1, true));
        tell(p, "received");
        returnHome(p, event, true);
    }

    public static void open(Client c, int capacity) {
        Character gm = c.getPlayer();
        MapleMap map = gm.getMap();
        Channel channel = c.getChannelServer();
        if (capacity <= 0 || map == null || map.getEventInstance() != null || gm.getEventInstance() != null
                || map.getId() == MapId.EVENT_WINNER || map.getId() == MapId.EVENT_EXIT
                || (map.isEventMap() && !supported(map.getId()))) {
            tell(gm, "invalid");
            return;
        }
        Event event = new Event(map.getId(), capacity, map.getMapName());
        if (event.teamGame() && capacity < 2) {
            tell(gm, "two");
            return;
        }
        synchronized (channel) {
            if (channel.getEvent() != null) {
                tell(gm, "busy");
                return;
            }
            channel.setEvent(event);
        }
        String message = I18nUtil.getMessage("ChannelEvent.invite", channel.getId(), event.location(), capacity);
        if (event.getMapId() == MapId.EVENT_FIND_THE_JEWEL) tell(gm, "treasure");
        channel.broadcastPacket(PacketCreator.earnTitleMessage(message));
        channel.broadcastPacket(PacketCreator.serverNotice(6, message));
    }

    static boolean supported(int id) {
        return switch (id) {
            case MapId.EVENT_FIND_THE_JEWEL, MapId.EVENT_OX_QUIZ, MapId.EVENT_PHYSICAL_FITNESS,
                    MapId.EVENT_OLA_OLA_0, MapId.EVENT_OLA_OLA_1, MapId.EVENT_OLA_OLA_2,
                    MapId.EVENT_OLA_OLA_3, MapId.EVENT_OLA_OLA_4, MapId.EVENT_SNOWBALL,
                    MapId.EVENT_SNOWBALL_ENTRANCE, MapId.EVENT_COCONUT_HARVEST -> true;
            default -> false;
        };
    }

    public static void play(Client c) {
        Character gm = c.getPlayer();
        Channel channel = c.getChannelServer();
        Event event = channel.getEvent();
        if (event == null || event.getMapId() != gm.getMapId() || !supported(event.getMapId())) {
            tell(gm, "invalid");
            return;
        }
        synchronized (event.lifecycle) {
            if (channel.getEvent() != event || event.phase() != Event.Phase.OPEN) {
                tell(gm, "busy");
                return;
            }
            MapleMap map = gm.getMap();
            if (event.getMapId() == MapId.EVENT_SNOWBALL_ENTRANCE) {
                map = channel.getMapFactory().getMap(MapId.EVENT_SNOWBALL);
            }
            if (map == null || map.eventStarted()
                    || event.players().stream().anyMatch(p -> !ready(p) || p.getMap() != gm.getMap())
                    || !event.begin(channel, map)) {
                tell(gm, "notReady");
                return;
            }
            try {
                startGame(channel, event, map);
                tell(gm, "started");
            } catch (RuntimeException failure) {
                failed(channel, event, failure);
                tell(gm, "failed");
            }
        }
    }

    private static void startGame(Channel channel, Event event, MapleMap map) {
        map.setEventStarted(true);
        for (Character p : event.players()) {
            if (!event.competing(p) || p.getMapId() != event.getMapId()) throw new IllegalStateException("Participant left");
        }
        switch (map.getId()) {
            case MapId.EVENT_COCONUT_HARVEST -> {
                for (Character p : event.players()) p.sendPacket(PacketCreator.showForcedEquip(event.team(p.getId())));
                map.broadcastMessage(PacketCreator.coconutScore(0, 0));
                Coconut game = new Coconut(map);
                map.setCoconut(game);
                event.onStop(game::stop);
                game.startEvent();
            }
            case MapId.EVENT_SNOWBALL -> {
                for (Character p : event.players()) {
                    p.changeMap(map, map.getPortal("st0" + event.team(p.getId())));
                    if (p.getMapId() != map.getId()) throw new IllegalStateException("Snowball transfer failed");
                    p.sendPacket(PacketCreator.showForcedEquip(event.team(p.getId())));
                }
                Snowball zero = new Snowball(0, map);
                Snowball one = new Snowball(1, map);
                map.setSnowball(0, zero);
                map.setSnowball(1, one);
                event.onStop(() -> { zero.stop(); one.stop(); });
                zero.startEvent();
            }
            case MapId.EVENT_OX_QUIZ -> {
                OxQuiz quiz = new OxQuiz(map);
                map.setOx(quiz);
                map.setOxQuiz(true);
                event.onStop(() -> { map.setOx(null); map.setOxQuiz(false); });
                quiz.sendQuestion();
            }
            default -> {
                Portal gate = map.getPortal("join00");
                if (gate == null) throw new IllegalStateException("No join00 portal");
                gate.setPortalStatus(true);
                for (Character p : event.players()) {
                    if (map.getId() == MapId.EVENT_PHYSICAL_FITNESS) {
                        p.setFitness(new Fitness(p));
                        p.getFitness().startFitness();
                    } else if (MapId.isOlaOla(map.getId())) {
                        p.setOla(new Ola(p));
                        p.getOla().startOla();
                    } else tell(p, "started");
                }
                if (map.getId() != MapId.EVENT_FIND_THE_JEWEL) {
                    event.later(MapId.isOlaOla(map.getId()) ? 360000 : 900000, () -> finish(channel, event));
                }
            }
        }
    }

    public static void cancel(Client c, boolean thisMapOnly) {
        Channel channel = c.getChannelServer();
        Event event = channel.getEvent();
        if (event == null || thisMapOnly && !event.includes(c.getPlayer().getMapId())) {
            tell(c.getPlayer(), "invalid");
            return;
        }
        finish(channel, event);
        c.getPlayer().dropMessage(5, I18nUtil.getMessage("EndEventCommand.message2"));
    }

    static void failed(Channel channel, Event event, RuntimeException failure) {
        log.warn("Channel event {} stopped", event.getMapId(), failure);
        finish(channel, event);
    }

    static void teamResult(Channel channel, Event event, int winner) {
        if (winner >= 0) {
            for (Character p : event.players()) {
                if (event.competing(p) && event.team(p.getId()) == winner) event.qualify(p);
            }
        }
        finish(channel, event);
    }

    static void disqualify(Character p, Event event) {
        event.eliminate(p.getId());
        returnHome(p, event, p.getClient().getCM() == null);
    }

    /** Only the final course portal grants a win. OX has a direct portal but judges answers itself. */
    public static boolean courseFinish(Client c, Portal portal) {
        Character p = c.getPlayer();
        Event event = p.channelActivity();
        int id = p.getMapId();
        if (portal.getTargetMapId() != MapId.EVENT_WINNER) {
            if (!"join00".equals(portal.getName()) || !supported(id)
                    || (event != null && event.competing(p))) return false;
            tell(p, "waiting");
            c.sendPacket(PacketCreator.enableActions());
            return true;
        }
        if (event == null || !event.competing(p) || !(id == MapId.FITNESS_EVENT_LAST
                || MapId.isOlaOla(id) && id % 100 == 3)) {
            tell(p, "waiting");
            c.sendPacket(PacketCreator.enableActions());
            return true;
        }
        completeCourse(c, event);
        return true;
    }

    public static boolean olaPortal(Client c, Portal portal) {
        Character p = c.getPlayer();
        Event event = p.channelActivity();
        int stage = p.getMapId() - MapId.EVENT_OLA_OLA_0;
        if (event == null || event.getMapId() != MapId.EVENT_OLA_OLA_0 || stage < 0 || stage > 2
                || !event.competing(p) || !"rand_ola".equals(portal.getScriptName())) return false;
        synchronized (event.lifecycle) {
            if (!event.competing(p)) return false;
            String correct = "ch" + (event.olaDoor(stage) < 10 ? "0" : "") + event.olaDoor(stage);
            if (!correct.equals(portal.getName())) p.changeMap(p.getMapId(), "start00");
            else if (stage < 2) p.changeMap(p.getMapId() + 1, "start00");
            else completeCourse(c, event);
        }
        return true;
    }

    private static void completeCourse(Client c, Event event) {
        synchronized (event.lifecycle) {
            Character p = c.getPlayer();
            if (!event.competing(p)) return;
            p.changeMap(MapId.EVENT_WINNER);
            if (p.getMapId() == MapId.EVENT_WINNER && event.qualify(p)) {
                tell(p, "winner");
                if (event.players().stream().noneMatch(event::competing)) finish(c.getChannelServer(), event);
            }
        }
    }

    static void finish(Channel channel, Event event) {
        synchronized (event.lifecycle) {
            if (channel.getEvent() != event || !event.close()) return;
            synchronized (channel) {
                if (channel.getEvent() == event) channel.setEvent(null);
            }
            for (Character p : event.players()) {
                if (p.channelActivity() != event) continue;
                try {
                    if (event.won(p.getId())) {
                        if (p.getMapId() != MapId.EVENT_WINNER) p.changeMap(MapId.EVENT_WINNER);
                        tell(p, "winner");
                    } else {
                        returnHome(p, event, p.getClient().getCM() == null);
                    }
                } catch (RuntimeException failure) {
                    log.warn("Event settlement failed for {}", p.getId(), failure);
                    tell(p, "retry");
                }
            }
        }
    }
}
