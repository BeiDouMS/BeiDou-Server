package org.gms.client;

import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

@ExtendWith(OfflineGameContext.class)
class CannoneerAdvancementTest {
    @Test
    void beginnerNeedsTheSavedOriginEvenAfterChangingMaps() {
        Character player = Character.getDefault(mock(Client.class));
        player.setLevel(10);
        assertEquals(0, player.nextCannoneerJob());
        assertFalse(player.advanceCannoneer(501));
        player.getAreaInfos().put((short) -28211, "cannoneer");
        assertTrue(player.isCannoneerBeginner());
        assertEquals(501, player.nextCannoneerJob());
        // 模拟已切换角色的旧连接。不能对新角色发装或推进旧角色的转职。
        assertFalse(player.advanceCannoneer(501));
        assertSame(Job.BEGINNER, player.getJob());
    }

    @Test
    void staleConfirmationsAndSkippedTiersNeverAdvance() {
        Character player = Character.getDefault(mock(Client.class));
        int[] ids = {0, 501, 530, 531, 532};
        int[] levels = {10, 30, 70, 120};
        player.getAreaInfos().put((short) -28211, "cannoneer");
        for (int i = 0; i < levels.length; i++) {
            player.setJob(Job.getById(ids[i]));
            assertEquals(ids[i + 1], player.nextCannoneerJob());
            assertEquals(levels[i], player.nextCannoneerLevel());
            player.setLevel(levels[i] - 1);
            assertFalse(player.advanceCannoneer(ids[i + 1]));
            player.setLevel(levels[i]);
            for (int id : ids) if (id != ids[i + 1]) assertFalse(player.advanceCannoneer(id));
            assertEquals(ids[i], player.getJob().getId());
        }
        player.setJob(Job.CANNONEER4);
        assertEquals(0, player.nextCannoneerJob());
        assertFalse(player.advanceCannoneer(532));
    }
}
