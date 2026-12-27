package org.gms.server.maps;

import org.gms.client.Character;
import org.gms.server.life.MonsterDropEntry;
import org.gms.server.life.MonsterInformationProvider;

import java.util.ArrayList;
import java.util.List;

/** Native quest 8604 and 8605 refer to the rider, whose local 083 ID is 9410004. */
final class NightMarketDrops {
    private NightMarketDrops() {}

    static List<MonsterDropEntry> forRider(Character owner, int field, int limit, List<MonsterDropEntry> loot,
                                          MonsterInformationProvider source) {
        if ((field != 740010300 && field != 740010400) || FieldLimit.DROP_LIMIT.check(limit)
                || owner == null || owner.getMapId() != field || owner.getEventInstance() != null
                || !owner.isAlive()) return loot;
        boolean helmet = owner.getQuestStatus(8604) == 1 && owner.getItemQuantity(4000202, false) < 100;
        boolean phone = owner.getQuestStatus(8605) == 1 && owner.getItemQuantity(4031296, false) == 0;
        if (helmet == phone) return loot; // Both active would contradict the prerequisite.
        int item = helmet ? 4000202 : 4031296;
        if (loot.stream().anyMatch(row -> row.itemId == item)
                || !source.hasNoDropSource(field, item, 9410004, 9410784)) return loot;

        // Use the normal drop roll, visibility and pickup path. Never modify the provider's cached list.
        var copy = new ArrayList<>(loot);
        copy.add(new MonsterDropEntry(item, 1_000_000, 1, 1, (short) (helmet ? 8604 : 8605)));
        return copy;
    }
}
