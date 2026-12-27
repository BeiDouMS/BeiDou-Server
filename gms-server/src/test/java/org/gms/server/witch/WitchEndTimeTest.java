package org.gms.server.witch;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class WitchEndTimeTest {
    @Test void expiryIsDifferentFromAnUnsetDeadline() {
        assertEquals(-1, WitchConfigManager.remainingSeconds(-10));
        assertEquals(-1, WitchConfigManager.remainingSeconds(0));
        assertEquals(1, WitchConfigManager.remainingSeconds(1));
        assertEquals(1, WitchConfigManager.remainingSeconds(1000));
        assertEquals(2, WitchConfigManager.remainingSeconds(1001));
        assertEquals(Integer.MAX_VALUE, WitchConfigManager.remainingSeconds(Long.MAX_VALUE));
    }
}
