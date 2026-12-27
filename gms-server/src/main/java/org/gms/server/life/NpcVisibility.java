package org.gms.server.life;

import org.gms.client.Character;
import org.gms.server.maps.MapObject;

import java.time.LocalDateTime;

/** Personal visibility predicates recorded on the seven imported NPCs.
 * The hidden default is significant. Neither a missing quest nor a different
 * character standing beside this one can satisfy that quest's condition.
 */
public final class NpcVisibility {
    private static final LocalDateTime CHAMPION_START = LocalDateTime.of(2025, 8, 20, 9, 0);

    private NpcVisibility() {}

    static boolean conditional(int id) {
        return switch (id) {
            case 3005265, 3007044, 3007154, 3007155, 3007156, 3007157, 9010112 -> true;
            default -> false;
        };
    }

    static boolean visible(int npc, Character viewer, LocalDateTime now) {
        if (!conditional(npc)) return true;
        if (viewer == null) return false;
        return switch (npc) {
            case 3005265 -> "h1".equals(viewer.peekQuestFlag(38200, 65));
            case 3007044 -> viewer.getQuestStatus(38653) == 2;
            case 3007154, 3007155, 3007156, 3007157 ->
                    "h1".equals(viewer.peekQuestFlag(36540, npc - 3007100));
            case 9010112 -> !now.isBefore(CHAMPION_START);
            default -> false;
        };
    }

    /** A quest id is an unsigned 16-bit field even when stored as a Java short. */
    public static void refresh(Character viewer, int quest) {
        int id = quest & 0xffff;
        if (id != 36540 && id != 38200 && id != 38653) return;
        var map = viewer.getMap();
        if (map == null || viewer.isChangingMaps() || !viewer.isLoggedInWorld()) return;
        for (MapObject object : map.getMapObjects()) {
            if (!(object instanceof NPC npc)) continue;
            int n = npc.getId();
            if (!(id == 36540 && n >= 3007154 && n <= 3007157
                    || id == 38200 && n == 3005265 || id == 38653 && n == 3007044)) continue;
            if (viewer.getMap() != map || viewer.isChangingMaps()) return;
            if (npc.visibleTo(viewer)) npc.sendSpawnData(viewer.getClient());
            else npc.sendDestroyData(viewer.getClient());
        }
    }
}
