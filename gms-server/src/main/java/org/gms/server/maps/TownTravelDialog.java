package org.gms.server.maps;

import org.gms.client.Character;
import org.gms.scripting.npc.NPCConversationManager;
import org.gms.util.I18nUtil;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

/** A 083 conversation over the locally available town destinations.
 * Slots are bound to one page and never accepted as map IDs from the client.
 */
public final class TownTravelDialog {
    private static final int PAGE_SIZE = 5;
    private static final int PREVIOUS = 600, NEXT = 601;
    private static final int TOWN_GUIDE = 9010113, ACADEMY = 2230212;
    private static final int[] REGION_TOWNS = {
            100000000, 101000000, 102000000, 103000000, 104000000, 120000100,
            130000200, 140000000, 211000000, 250000000, 251000000, 310000000,
            101050000, 105000000, 200000000, 230000000, 260000000, 240000000,
            220000000, 221000000, 261000000, 270000000, 310070000,
            800000000, 807000000, 740000000, 741000000,
            400000000, 401040000, 402000000, 410000500, 410000800, 410003010,
            410007520, 410007600, 450001000, 450014050, 450002000, 450015060,
            450003000, 450005000, 450006130, 450016000, 450009300, 450011320, 450012300
    };
    private static final int[] ACADEMY_TOWNS = {
            100000000, 101000000, 102000000, 103000000, 104000000, 105000000,
            120000000, 130000000, 140000000, 200000000, 211000000, 220000000,
            221000000, 222000000, 230000000, 240000000, 250000000, 251000000,
            260000100, 261000000, 310000000, 101050000
    };
    // Only standard hubs with no story gate may be offered as a first visit.
    private static final Set<Integer> HUBS = Set.of(
            100000000, 101000000, 102000000, 103000000, 104000000,
            200000000, 211000000, 220000000, 221000000, 230000000,
            240000000, 250000000, 251000000, 260000000, 261000000);

    private final NPCConversationManager cm;
    private final Character player;
    private final MapleMap origin;
    private final int guide;
    private final List<Integer> choices;
    private int page;
    private Integer quoted;
    private boolean closed;

    private TownTravelDialog(NPCConversationManager cm) {
        this.cm = cm;
        player = cm.getPlayer();
        guide = cm.getNpc();
        origin = player.getMap();
        int[] table = guide == ACADEMY ? ACADEMY_TOWNS : REGION_TOWNS;
        var recent = player.getLastVisitedMapIds();
        choices = Arrays.stream(table).filter(id -> id != player.getMapId() && eligible(id, recent))
                .boxed().toList();
    }

    public static TownTravelDialog open(NPCConversationManager cm) {
        var menu = new TownTravelDialog(cm);
        if (menu.validSource()) menu.showPage();
        else menu.finish(true);
        return menu;
    }

    private boolean validSource() {
        if (origin == null || player.getMap() != origin || cm.getPlayer() != player
                || player.getMapId() != origin.getId() || !available(player, origin)
                || !origin.isTown() || !origin.containsNPC(guide)) return false;
        return switch (guide) {
            case TOWN_GUIDE -> origin.getId() == 741000000 || origin.getId() == 410007520;
            case ACADEMY -> origin.getId() == 241020110;
            default -> false;
        };
    }

    static boolean available(Character p, MapleMap from) {
        return p.isAlive() && p.isLoggedInWorld() && !p.isChangingMaps() && p.getTrade() == null
                && p.getEventInstance() == null && p.channelActivity() == null
                && from.getEventInstance() == null && !FieldLimit.CANNOTMIGRATE.check(from.getFieldLimit());
    }

    private boolean eligible(int id, List<Integer> recent) {
        if (HUBS.contains(id)) return true;
        if (!recent.contains(id) && !player.isTrockMap(id) && !player.isVipTrockMap(id)) return false;
        return player.getLevel() >= switch (id) {
            case 270000000 -> 20;
            case 450001000 -> 200;
            case 450014050 -> 205;
            case 450002000 -> 210;
            case 450015060 -> 215;
            case 450003000 -> 220;
            case 450005000 -> 225;
            case 450006130 -> 230;
            case 450016000 -> 240;
            case 450009300 -> 245;
            case 450011320 -> 250;
            case 450012300 -> 255;
            case 410000500 -> 260;
            case 410000800 -> 265;
            case 410003010 -> 270;
            case 410007520 -> 280;
            case 410007600 -> 285;
            default -> 1;
        };
    }

    private void showPage() {
        int start = page * PAGE_SIZE;
        int end = Math.min(start + PAGE_SIZE, choices.size());
        int pages = (choices.size() + PAGE_SIZE - 1) / PAGE_SIZE;
        StringBuilder text = new StringBuilder(I18nUtil.getMessage("RegionalGate.heading", page + 1, pages));
        for (int i = start; i < end; i++) {
            text.append("\r\n#b#L").append(i).append("##m").append(choices.get(i)).append("##l#k");
        }
        text.append("\r\n");
        if (page > 0) text.append("#L").append(PREVIOUS).append("#")
                .append(I18nUtil.getMessage("RegionalGate.previous")).append("#l   ");
        if (end < choices.size()) text.append("#L").append(NEXT).append("#")
                .append(I18nUtil.getMessage("RegionalGate.next")).append("#l");
        cm.sendSimple(text.toString());
    }

    public synchronized void answer(int mode, int type, int selection) {
        if (closed) return;
        if (mode != 1 || !validSource()) {
            finish(false);
            return;
        }
        if (quoted != null) {
            if (type != 1 || !eligible(quoted, player.getLastVisitedMapIds())) {
                finish(false);
                return;
            }
            MapleMap target = FieldPassage.destination(player, quoted);
            // The first Temple of Time spawn runs go_futuredoor. Its second sp is neutral.
            Portal arrival = target == null ? null : target.getPortal(quoted == 270000000 ? 1 : 0);
            if (target == null || target == origin || !target.isTown() || target.getEventInstance() != null
                    || FieldLimit.CANNOTMIGRATE.check(target.getFieldLimit())
                    || !FieldPassage.usable(arrival) || arrival.getType() != 0 || !"sp".equals(arrival.getName())
                    || arrival.getScriptName() != null || !validSource()) {
                finish(true);
                return;
            }
            finish(false);
            player.changeMap(target, arrival);
            return;
        }
        int first = page * PAGE_SIZE;
        if (type != 4) {
            finish(false);
        } else if (selection == NEXT && first + PAGE_SIZE < choices.size()) {
            page++;
            showPage();
        } else if (selection == PREVIOUS && page > 0) {
            page--;
            showPage();
        } else if (selection >= first && selection < Math.min(first + PAGE_SIZE, choices.size())) {
            quoted = choices.get(selection);
            cm.sendYesNo(I18nUtil.getMessage("RegionalGate.confirm", quoted.toString()));
        } else {
            finish(false);
        }
    }

    private void finish(boolean error) {
        closed = true;
        if (error) cm.sendOk(I18nUtil.getMessage("RegionalGate.unavailable"));
        cm.dispose();
    }
}
