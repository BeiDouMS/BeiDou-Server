package org.gms.combat.element;

import org.junit.jupiter.api.Test;

import static org.gms.combat.element.ElementCode.*;
import static org.gms.server.life.ElementalEffectiveness.WEAK;
import static org.gms.server.life.ElementalEffectiveness.STRONG;
import static org.gms.server.life.ElementalEffectiveness.IMMUNE;
import static org.junit.jupiter.api.Assertions.*;

class ElementalSettledDamageTest {
    private final ElementalSnapshot fire = ElementalSnapshot.builder().activeElem((byte) 1).build();

    @Test void weakAndStrongOnlyOnce() {
        assertEquals(2250, ElementalSettledDamage.resolve(fire, NEUTRAL, NEUTRAL, 15000, e -> WEAK, null).getBonusDamage());
        assertEquals(750, ElementalSettledDamage.resolve(fire, NEUTRAL, NEUTRAL, 5000, e -> STRONG, null).getBonusDamage());
        assertEquals(1500, ElementalSettledDamage.resolve(fire, NEUTRAL, NEUTRAL, 10000, e -> WEAK, null).getBonusDamage());
    }

    @Test void nativeAndChargePrecedence() {
        assertEquals(5175, ElementalSettledDamage.resolve(fire, FIRE, ICE, 30000, e -> WEAK, null).getBonusDamage());
        assertEquals(750, ElementalSettledDamage.resolve(fire, ICE, FIRE, 15000, e -> e == ICE ? WEAK : STRONG, null).getBonusDamage());
        assertEquals(2250, ElementalSettledDamage.resolve(fire, NEUTRAL, ICE, 5000, e -> e == ICE ? STRONG : WEAK, null).getBonusDamage());
    }

    @Test void noBaseForBlockedOrEmptyHit() {
        assertEquals(0, ElementalSettledDamage.resolve(fire, ICE, null, 1, e -> e == ICE ? IMMUNE : WEAK, null).getBonusDamage());
        assertEquals(0, ElementalSettledDamage.resolve(fire, FIRE, null, 0, e -> WEAK, null).getBonusDamage());
        assertEquals(0, ElementalSettledDamage.resolve(null, FIRE, null, 2000, e -> WEAK, null).getBonusDamage());
    }
}
