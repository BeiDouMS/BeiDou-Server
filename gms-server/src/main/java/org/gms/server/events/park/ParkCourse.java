package org.gms.server.events.park;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/** A field is a course base + a stage in hundreds + the instance suffix. */
public final class ParkCourse {
    public static final int LOBBY = 951000000;
    public static final int SLOTS = 16;
    public static final int STAGES = 6;
    public static final long DURATION_MS = 1_200_000L;
    public static final int DAILY = 10;
    public static final int FIRST_BOX = 2434745;
    public static final int BOX_COUNT = 2;

    // 197's three lobby portals all open the same two choices in 怪物公园入场3.
    // The presence of another template in the map inventory is not admission.
    static final int FIRST = 954050000;
    static final int SECOND = 954060000;
    private static final List<Set<Integer>> FIRST_WAVES = List.of(
            Set.of(9800114,9800115), Set.of(9800115,9800116), Set.of(9800116,9800117),
            Set.of(9800117,9800118), Set.of(9800114,9800115,9800116,9800117,9800118),
            Set.of(9800114,9800115,9800116,9800117,9800118));
    private static final List<Set<Integer>> SECOND_WAVES = List.of(
            Set.of(9800179), Set.of(9800179,9800180), Set.of(9800181),
            Set.of(9800182), Set.of(9800183,9800184), Set.of(9800185,9800186));

    private ParkCourse() {}

    public static boolean isField(int id) {
        int family = id / 1_000_000;
        int course = id / 10_000 % 100;
        return (family == 952 && course < 6 || family == 953 && course < 10 || family == 954 && course < 7)
                && id % 10_000 / 100 < STAGES && id % 100 < SLOTS;
    }

    static int box(LocalDate day) {
        return FIRST_BOX + day.getDayOfWeek().getValue() % 7;
    }

    static LocalDate today() {
        return LocalDate.now();
    }

    static boolean offered(int base) {
        return base == FIRST || base == SECOND;
    }

    static Set<Integer> expected(int base, int stage) {
        if (!offered(base)) throw new IllegalArgumentException("Unknown route");
        return (base == FIRST ? FIRST_WAVES : SECOND_WAVES).get(stage);
    }

    static boolean validLevel(int level) {
        return level >= 200 && level <= 999;
    }

    static boolean isFinal(int stage) {
        return stage == STAGES - 1;
    }
}
