package org.gms.util;

import org.gms.provider.DataTool;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

class SkillFormulaTest {
    @Test
    void cannonTurretKeepsAllLevelsWithResourceLineEndings() {
        assertTimeoutPreemptively(Duration.ofSeconds(3), () -> {
            for (int n = 1; n <= 20; ++n) {
                assertEquals(260 + 10 * n, DataTool.parseEval("260+10*x\r\n", n, -1));
                assertEquals(35 + 2 * n, DataTool.parseEval("35+2*x\r\n", n, -1));
                assertEquals(1 + n / 5, DataTool.parseEval("1+d(x/5)\r\n", n, -1));
                assertEquals(405 + 11 * n, DataTool.parseEval("405+11*x\r\n", n, -1));
                assertEquals(3 * ((n + 1) / 2), DataTool.parseEval("3*u(x/2)", n, -1));
            }
        });
    }

    @Test
    void invalidTokensOrUnclosedGroupsFallBackWithoutBlockingStartup() {
        assertTimeoutPreemptively(Duration.ofSeconds(3), () -> {
            for (String input : new String[]{"20*x?", "3+u(x/2", "(", " ", "5+)", "x + ?"}) {
                assertEquals(-7, DataTool.parseEval(input, 3, -7), input);
            }
        });
    }
}
