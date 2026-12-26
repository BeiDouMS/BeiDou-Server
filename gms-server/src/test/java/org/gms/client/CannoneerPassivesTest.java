package org.gms.client;

import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(OfflineGameContext.class)
class CannoneerPassivesTest {
    @Test
    void weaponAndStageControlOnlyTheirOwnBonuses() {
        var max = Map.of(5010003, 10, 5300008, 5, 5300009, 10, 5310006, 10, 5310007, 9);
        assertEquals(new CannoneerTraining.Passives(0, 0, 0, 0), CannoneerTraining.passives(522, true, max::get));
        assertEquals(new CannoneerTraining.Passives(0, 0, 20, 0), CannoneerTraining.passives(501, true, max::get));
        assertEquals(new CannoneerTraining.Passives(50, 30, 20, 0), CannoneerTraining.passives(530, true, max::get));
        assertEquals(new CannoneerTraining.Passives(30, 30, 60, 20), CannoneerTraining.passives(531, false, max::get));
        assertEquals(new CannoneerTraining.Passives(50, 30, 60, 20), CannoneerTraining.passives(532, true, max::get));
        for (int id : max.keySet()) assertTrue(CannoneerTraining.changesStats(id));
        assertFalse(CannoneerTraining.changesStats(5321000));
    }

    @Test
    void hpHasNoUnlearnedBonusAndRoundsDownBeforeExistingCaps() {
        assertEquals(123, CannoneerTraining.passives(531, true, id -> 0).withHp(123));
        assertEquals(127, CannoneerTraining.passives(531, true, id -> id == 5310007 ? 1 : 0).withHp(123));
        assertEquals(147, CannoneerTraining.passives(531, true, id -> id == 5310007 ? 9 : 0).withHp(123));
    }
}
