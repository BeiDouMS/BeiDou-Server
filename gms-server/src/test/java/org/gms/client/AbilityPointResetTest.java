package org.gms.client;

import org.gms.config.GameConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AbilityPointResetTest {
    private final AbstractCharacterObject player = mock(AbstractCharacterObject.class,
            withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
    private final AbstractCharacterListener listener = mock(AbstractCharacterListener.class);
    private MockedStatic<GameConfig> config;

    @BeforeEach
    void setup() {
        config = mockStatic(GameConfig.class);
        config.when(() -> GameConfig.getServerInt("max_ap")).thenReturn(999);
        player.setListener(listener);
        player.setStr(8);
        player.setDex(4);
        player.setInt(999);
        player.setLuk(9);
        player.setRemainingAp(3);
        player.loadHpMpPoolsFromDb(1400, 500, 2000, 600);
    }

    @AfterEach
    void tearDown() {
        config.close();
    }

    @Test
    void rejectWithoutPartialUpdates() {
        assertFalse(player.resetAbilityPoint(Stat.STR, Stat.INT, 1, 1, false));
        assertFalse(player.resetAbilityPoint(Stat.STR, Stat.STR, 1, 1, false));
        assertFalse(player.resetAbilityPoint(Stat.DEX, Stat.STR, 1, 1, false));
        assertFalse(player.resetAbilityPoint(Stat.STR, Stat.HP, 1, 1, false));
        assertFalse(player.resetAbilityPoint(Stat.STR, null, 1, 1, false));
        assertFalse(player.resetAbilityPoint(Stat.MAXHP, Stat.MAXMP, 12, 8, false));
        assertEquals(8, player.getStr());
        assertEquals(4, player.getDex());
        assertEquals(999, player.getInt());
        assertEquals(3, player.getRemainingAp());
        assertEquals(2000, player.getMaxHp());
        assertEquals(600, player.getMaxMp());
        verifyNoInteractions(listener);
    }

    @Test
    void directSwapDoesNotTouchUnspentApOrHighHp() {
        player.loadHpMpPoolsFromDb(80000, 500, 90000, 600);
        player.setRemainingAp(0);
        assertTrue(player.resetAbilityPoint(Stat.STR, Stat.DEX, 1, 1, false));
        assertEquals(Map.of(Stat.STR, 7, Stat.DEX, 5), player.statUpdates);
        assertEquals(0, player.getRemainingAp());
        assertEquals(80000, player.getHp());
        assertEquals(90000, player.getMaxHp());
        verify(listener).onAnnounceStatPoolUpdate();
    }

    @Test
    void poolCapRejectsBothEndsAndPreservesSpentPoint() {
        player.setHpMpApUsed(1);
        player.loadHpMpPoolsFromDb(1400, 500, 2000, 29999);
        assertFalse(player.resetAbilityPoint(Stat.MAXHP, Stat.MAXMP, 12, 8, false));
        assertEquals(1, player.getHpMpApUsed());
        assertEquals(1400, player.getHp());
        assertEquals(2000, player.getMaxHp());
        assertEquals(29999, player.getMaxMp());
        verifyNoInteractions(listener);
    }

    @Test
    void poolTransferAnnouncesOneConsistentChange() {
        player.setHpMpApUsed(1);
        assertTrue(player.resetAbilityPoint(Stat.MAXHP, Stat.MAXMP, 12, 8, false));
        assertEquals(Map.of(Stat.MAXHP, 1988, Stat.HP, 1388, Stat.MAXMP, 608, Stat.MP, 500),
                player.statUpdates);
        assertEquals(1, player.getHpMpApUsed());
        assertEquals(3, player.getRemainingAp());
        verify(listener).onAnnounceStatPoolUpdate();
    }

    @Test
    void enteringAndLeavingPoolAccountsForOnePoint() {
        assertTrue(player.resetAbilityPoint(Stat.LUK, Stat.MAXMP, 1, 8, true));
        assertEquals(1, player.getHpMpApUsed());
        assertEquals(8, player.getLuk());
        assertTrue(player.resetAbilityPoint(Stat.MAXMP, Stat.DEX, 12, 1, true));
        assertEquals(0, player.getHpMpApUsed());
        assertEquals(596, player.getMaxMp());
        assertEquals(500, player.getMp());
        assertEquals(5, player.getDex());
        assertEquals(3, player.getRemainingAp());
    }
}
