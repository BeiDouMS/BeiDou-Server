package org.gms.server.maps;

import org.gms.provider.Data;
import org.gms.provider.DataTool;

import java.util.Locale;
import java.util.function.Function;

/** Repair only the two audited ordinary paths. A present original or a changed reverse gate wins. */
final class FieldDoorRecovery {
    private FieldDoorRecovery() {}

    record Route(int from, int slot, int type, String exit, int missing,
                 int to, int backSlot, int backType, String arrival) {}
    private static final Route[] ROUTES = {
            new Route(18100, 5, 2, "st01", 18104, 18110, 1, 2, "st00"),
            new Route(18103, 3, 10, "st02", 18101, 18102, 3, 1, "st02")
    };

    static void restore(int field, Portal portal, Function<String, Data> read) {
        if (field != 18100 && field != 18103) return;
        if (!(portal instanceof GenericPortal exit) || !FieldPassage.usable(exit)
                || exit.getScriptName() != null) return;
        for (Route r : ROUTES) {
            if (field != r.from || exit.getId() != r.slot || exit.getType() != r.type
                    || !r.exit.equals(exit.getName()) || !r.arrival.equals(exit.getTarget())
                    || exit.getTargetMapId() != r.missing) continue;
            String file = String.format(Locale.ROOT, "%09d.img", r.missing);
            if (read.apply("Map/Map0/" + file) != null || read.apply(file) != null) return;
            Data scene;
            try {
                var dest = FieldDataResolver.resolve(r.to, read);
                if (!FieldDataResolver.text(dest.info().getChildByPath("onUserEnter")).isEmpty()
                        || !FieldDataResolver.text(dest.info().getChildByPath("onFirstUserEnter")).isEmpty()) return;
                scene = dest.scene();
            } catch (IllegalStateException absent) {
                return;
            }
            if (!FieldDataResolver.children(scene, "foothold").iterator().hasNext()) return;
            boolean found = false;
            for (Data p : FieldDataResolver.children(scene, "portal")) {
                if (!r.arrival.equals(FieldDataResolver.text(p.getChildByPath("pn")))) continue;
                if (found || !Integer.toString(r.backSlot).equals(p.getName())
                        || DataTool.getInt(p.getChildByPath("pt"), -1) != r.backType
                        || DataTool.getInt(p.getChildByPath("tm"), -1) != r.from
                        || !r.exit.equals(FieldDataResolver.text(p.getChildByPath("tn")))
                        || !FieldDataResolver.text(p.getChildByPath("script")).isEmpty()
                        || p.getChildByPath("x") == null || p.getChildByPath("y") == null) return;
                found = true;
            }
            if (found) exit.setTargetMapId(r.to);
            return;
        }
    }
}
