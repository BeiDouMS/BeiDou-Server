package org.gms.server.maps;

import org.gms.server.maps.SplitCpuPlan.Placement;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SplitCpuPlanTest {
    @Test void noOverlapAndNoNewCpusOnHandoff() {
        assertThrows(IllegalArgumentException.class, () -> new Placement(1, 3, 4));
        assertThrows(IllegalArgumentException.class, () -> new Placement(1, 2, 5));
        assertThrows(IllegalArgumentException.class, () -> new Placement(1, 2, 6));
        assertThrows(IllegalArgumentException.class, () -> new Placement(0, 2, 4));
        var login = new Placement(1, 14, 16);
        assertThrows(IllegalArgumentException.class, () -> new SplitCpuPlan(login, new Placement(3, 4, 8), 1));
        assertThrows(IllegalArgumentException.class, () -> new SplitCpuPlan(login, new Placement(3, 4, 56), 1));
        assertThrows(IllegalArgumentException.class, () -> new SplitCpuPlan(login, new Placement(24, 4, 3), 1));
        var plan = new SplitCpuPlan(login, new Placement(3, 4, 24), 1);
        assertEquals(31, plan.combat().total());
    }
}
