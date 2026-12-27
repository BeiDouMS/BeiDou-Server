package org.gms.server.maps;

import org.gms.client.Character;
import org.gms.constants.id.MapId;
import org.gms.server.artisan.ArtisanWorkshop;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collection;

/** Resolves named arrivals before changing any player state. */
public final class FieldPassage {
    private static final Logger log = LoggerFactory.getLogger(FieldPassage.class);
    private FieldPassage() {}

    static boolean usable(Portal p) {
        return p != null && p.getPosition() != null && p.getId() >= 0 && p.getId() < 128
                && p.getType() != Portal.DOOR_PORTAL && p.getPortalStatus();
    }

    static Portal landing(int from, MapleMap to, Portal exit, Portal exact) {
        if (exact != null && exact.getType() != Portal.DOOR_PORTAL) return usable(exact) ? exact : null;
        var arrivals = new java.util.ArrayList<Portal>();
        for (int slot = 0; slot < 128; slot++) {
            Portal p = to.getPortal(slot);
            if (p != null) arrivals.add(p);
        }
        return landing(from, to.getId(), exit, null, arrivals);
    }

    static Portal landing(int from, int to, Portal exit, Portal exact, Collection<Portal> arrivals) {
        if (exact != null && exact.getType() != Portal.DOOR_PORTAL) return usable(exact) ? exact : null;
        if (from == to) return null;
        Portal reciprocal = null, spawn = null, manual = null;
        boolean ambiguous = false;
        for (Portal p : arrivals) {
            if (!usable(p) || p.getScriptName() != null) continue;
            boolean upKey = p.getType() == 1 || p.getType() == 2 || p.getType() == 10;
            // Some fields only contain a manual exit at slot 0. Never land on a touch trigger.
            if (upKey && p.getId() == 0) manual = p;
            if (p.getTargetMapId() == from && upKey && exit.getName() != null
                    && !exit.getName().isEmpty() && exit.getName().equals(p.getTarget())) {
                if (reciprocal != null) ambiguous = true;
                reciprocal = p;
            }
            if (p.getType() >= 0 && p.getType() <= 1 && (p.getTargetMapId() == MapId.NONE || p.getTargetMapId() == -1)
                    && (spawn == null || p.getId() < spawn.getId())) spawn = p;
        }
        if (!ambiguous && reciprocal != null) return reciprocal;
        return spawn != null ? spawn : manual;
    }

    static MapleMap destination(Character player, int id) {
        if (id < 0 || id >= MapId.NONE) return null;
        try {
            MapleMap map = player.getWarpMap(id);
            return map != null && map.getId() == id ? map : null;
        } catch (RuntimeException ex) {
            log.warn("Field unavailable for travel from {} to {}", player.getMapId(), id, ex);
            return null;
        }
    }

    // These pairs were checked against actual map, portal name and script. Never infer a quest gate from a prefix.
    static int target(int field, String portal, String script) {
        if (portal == null || script == null) return MapId.NONE;
        return switch (field + "/" + portal + "/" + script) {
            case "241000100/market00/market29", "241020100/market00/market30",
                 "701210000/market00/market201", "865000000/market00/market110",
                 "866000000/market34/market34" -> 910000000;
            case "105000000/profession/profession20", "241000120/profession/profession30",
                 "241020120/profession/profession31", "310000000/profession/profession09",
                 "400000000/profession/profession21", "701100000/profession/profession202",
                 "701100011/profession/profession202", "865000000/profession/profession110" -> 910001000;
            case "101020400/kine_gate/kine_gate" -> 331001000;
            case "331001000/kine_gate/kine_gate" -> 101020400;
            // Literal warps in the older scripts. Only enable the verified source/exit pairs.
            case "100020400/in00/enterGhostMS" -> 100020401;
            case "101050010/out00/OutElfKingRoom" -> 101050000;
            case "211060400/up00/2ndTowerTop" -> 211060401;
            case "211060600/up00/3rdTowerTop" -> 211060601;
            case "223000000/Ludi00/back_Ludi" -> 220000000;
            case "223000000/in00/in_FantasticPark" -> 223010000;
            case "223010100/in00/in_ghostHouse" -> 223010110;
            case "223010110/out00/out_ghostHouse" -> 223010100;
            case "229010000/in00/inhalloween" -> 229000000;
            case "310000000/in01/enterMansion" -> 310000004;
            case "310000000/in03/enterDangerHair" -> 310000003;
            case "310040100/east00/enterBlackMine", "310040210/in00/enterBlackWingHD" -> 310040200;
            case "402000000/north00/402000000_nth00" -> 402000300;
            default -> MapId.NONE;
        };
    }

    /** Only called when no local portal script exists. A script refusal must never fall through. */
    public static boolean missingScript(Character player, Portal exit) {
        int from = player.getMapId();
        int id = target(from, exit.getName(), exit.getScriptName());
        if (id == MapId.NONE || !exit.getPortalStatus() || !player.isAlive() || player.isChangingMaps()
                || player.getEventInstance() != null || player.channelActivity() != null || player.getTrade() != null
                || player.getMap().getPortal(exit.getId()) != exit) return false;
        if ((id == 211060401 || id == 211060601) && player.getLevel() < 110) {
            player.dropMessage(5, "Lv. 110+");
            return false;
        }
        MapleMap map = destination(player, id);
        if (map == null || player.getMapId() != from) return false;
        Portal arrival = switch (id) {
            case 910000000 -> map.getPortal("out00");
            case 331001000, 101020400 -> map.getPortal("kine_gate");
            case 100020401 -> map.getPortal("out00");
            case 101050000 -> map.getPortal("in00");
            case 310040200 -> map.getPortal("west00");
            case 402000300 -> map.getPortal("south00");
            default -> map.getPortal(0);
        };
        if (!usable(arrival) || player.getMapId() != from || !player.isAlive() || player.isChangingMaps()
                || player.getTrade() != null || player.getEventInstance() != null || player.channelActivity() != null
                || map.getEventInstance() != null || !exit.getPortalStatus() || player.getMap().getPortal(exit.getId()) != exit) return false;
        if (id == 910001000 && !ArtisanWorkshop.depart(player)) return false;
        if (id == 910000000) {
            if (player.getChalkboard() != null) return false;
            player.saveLocation("FREE_MARKET");
        }
        player.changeMap(map, arrival);
        return player.getMapId() == id;
    }
}
