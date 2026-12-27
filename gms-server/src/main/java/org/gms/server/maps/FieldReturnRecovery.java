package org.gms.server.maps;

import org.gms.constants.id.MapId;
import org.gms.provider.Data;
import org.gms.provider.DataTool;

import java.util.function.Function;
import java.util.function.IntPredicate;

/** Recovery only for verified broken death/logout destinations. Never used by portals or NPCs. */
final class FieldReturnRecovery {
    private FieldReturnRecovery() {}

    record Rule(int source, int broken, int safe, boolean death, boolean logout) {}

    // Same-area exits, not next stages. Retired instances without a usable exit use the public starter town.
    private static final Rule[] RULES = {
            new Rule(10100, 99999999, 10000, false, true),
            new Rule(14000, 233, 14000, true, false),
            new Rule(14010, 233, 14000, true, false),
            new Rule(14414, 14001, 14401, true, true),
            new Rule(17050, 170000, 17000, true, false),
            new Rule(17052, 170000, 17000, true, false),
            new Rule(17053, 170000, 17000, true, false),
            new Rule(17301, 170000, 17000, true, false),
            new Rule(17302, 170000, 17000, true, false),
            new Rule(552000030, 552000061, 552000000, true, false),
            new Rule(600000109, 610000109, 600000000, true, false),
            new Rule(610011108, 610011008, 600000000, true, false),
            new Rule(610064450, 61006440, 600000000, true, false),
            new Rule(708000429, 7080004, 708000400, false, true),
            new Rule(709000400, 709000100, 100000000, true, true),
            new Rule(743020103, 743000103, 743000000, true, true),
            new Rule(867136110, 100000, 100000000, true, true),
            new Rule(867250020, 867250113, 100000000, true, true),
            new Rule(867250030, 867250114, 100000000, true, true),
            new Rule(867250040, 867250115, 100000000, true, true),
            new Rule(867250050, 867250116, 100000000, true, true),
            new Rule(910000077, 910000078, 910000000, true, false),
            new Rule(910004018, 910004017, 100000000, true, true)
    };

    static int select(int source, int configured, boolean logout, IntPredicate usable) {
        if (configured == MapId.NONE || configured == source) return configured;
        for (Rule rule : RULES) {
            if (rule.source != source || rule.broken != configured || !(logout ? rule.logout : rule.death)) continue;
            if (usable.test(configured)) return configured;
            if (usable.test(rule.safe)) return rule.safe;
            // A partial install must not write a missing ID into the save.
            return source;
        }
        return configured;
    }

    static int resolve(int source, int configured, boolean logout, Function<String, Data> read) {
        return select(source, configured, logout, id -> {
            try {
                Data map = FieldDataResolver.resolve(id, read).scene();
                if (!FieldDataResolver.children(map, "foothold").iterator().hasNext()) return false;
                for (Data door : FieldDataResolver.children(map, "portal")) {
                    if (DataTool.getInt(door.getChildByPath("pt"), -1) == 0
                            && "sp".equals(FieldDataResolver.text(door.getChildByPath("pn")))
                            && FieldDataResolver.text(door.getChildByPath("script")).isEmpty()
                            && door.getChildByPath("x") != null && door.getChildByPath("y") != null) return true;
                }
                return false;
            } catch (IllegalStateException unavailable) {
                return false;
            }
        });
    }
}
