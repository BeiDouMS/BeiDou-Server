package org.gms.server.maps;

import org.gms.client.Character;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.scripting.event.EventInstanceManager;
import org.gms.scripting.portal.PortalPlayerInteraction;
import org.gms.util.PacketCreator;

import java.util.concurrent.atomic.AtomicInteger;

/** Exit tokens are distinct from monster drops. One per admitted role and cleared instance. */
public final class BalrogExit {
    private static final int LOBBY = 105100100, TROPHY = 4001261;
    private static final int READY = 0, TAKING = 1, RECEIVED = 2;

    private BalrogExit() {}

    private static AtomicInteger receipt(EventInstanceManager run, int cid) {
        String key = "balrogExit_" + cid;
        synchronized (run) {
            if (run.getObjectProperty(key) instanceof AtomicInteger existing) return existing;
            var fresh = new AtomicInteger(READY);
            run.setObjectProperty(key, fresh);
            return fresh;
        }
    }

    private static boolean eligible(EventInstanceManager run, Character p, String expected) {
        var manager = run.getEm();
        return !run.isEventDisposed() && run.isEventCleared() && manager != null
                && expected.equals(manager.getName()) && run.getPlayerById(p.getId()) == p
                && run.getIntProperty("admitted_" + p.getId()) == 1
                && run.getIntProperty("victoryClaimed") == 1;
    }

    public static boolean enter(PortalPlayerInteraction pi, String noSpace) {
        Character p = pi.getPlayer();
        var client = p.getClient();
        MapleMap room = p.getMap();
        Portal door = pi.getPortal();
        String expected = switch (p.getMapId()) {
            case 105100301 -> "BalrogBattle";
            case 105100401 -> "BalrogBattle_Easy";
            default -> null;
        };
        if (expected == null || room == null || room.getId() != p.getMapId() || door == null
                || door.getId() != 2 || room.getPortal(2) != door || !door.getPortalStatus()
                || !"out99".equals(door.getName()) || !"balog_end".equals(door.getScriptName())
                || !p.isAlive() || !p.isLoggedInWorld() || p.isChangingMaps() || p.getTrade() != null
                || client == null || client.getPlayer() != p) return false;

        EventInstanceManager run = p.getEventInstance();
        if (room.getEventInstance() != run) return false;
        // Uninstanced visitors must be able to leave but never obtain a token.
        if (run != null) {
            if (!eligible(run, p, expected)) return false;
            AtomicInteger claim = receipt(run, p.getId());
            if (claim.compareAndSet(READY, TAKING)) {
                boolean granted = false;
                try {
                    if (p.getMap() != room || p.getEventInstance() != run || client.getPlayer() != p
                            || p.getClient() != client || !eligible(run, p, expected)) return false;
                    int before = p.getItemQuantity(TROPHY, false);
                    try {
                        granted = InventoryManipulator.addDefaultGrant(client, TROPHY, (short) 1);
                    } catch (RuntimeException failure) {
                        // A notification can fail after mutation. Never replay a completed grant.
                        granted = p.getItemQuantity(TROPHY, false) > before;
                        throw failure;
                    }
                    if (!granted) {
                        pi.playerMessage(5, noSpace);
                        return false;
                    }
                    p.sendPacket(PacketCreator.getShowItemGain(TROPHY, (short) 1, true));
                } finally {
                    claim.set(granted ? RECEIVED : READY);
                }
            } else if (claim.get() != RECEIVED) return false;
        }

        if (p.getMap() != room || p.getEventInstance() != run || p.isChangingMaps()) return false;
        pi.playPortalSound();
        pi.warp(LOBBY, 0);
        return p.getMapId() == LOBBY;
    }
}
