package org.gms.client;

import org.gms.model.pojo.SkillEntry;
import org.gms.net.packet.Packet;
import org.gms.reincarnation.ReincarnationSkills;
import org.gms.support.OfflineGameContext;
import org.gms.util.DatabaseConnection;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;

import java.sql.SQLException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
@Timeout(35)
class CharacterSkillRemovalTest {
    @org.junit.jupiter.api.BeforeAll
    static void prepareConstantsBeforeWorkers() throws ClassNotFoundException {
        // 变更技能会查询隐藏技能常量。离线测试在主线程用空地图目录初始化，禁止访问真实资源。
        try (var providers = mockStatic(org.gms.provider.DataProviderFactory.class)) {
            var maps = mock(org.gms.provider.DataProvider.class);
            when(maps.getRoot()).thenReturn(mock(org.gms.provider.DataDirectoryEntry.class));
            providers.when(() -> org.gms.provider.DataProviderFactory.getDataProvider(any())).thenReturn(maps);
            Class.forName(org.gms.constants.game.GameConstants.class.getName());
        }
    }

    @Test void offlineRemovalUsesZeroOnlyOnTheWireAndKeepsOrdinaryZeroLevelSkills() throws Exception {
        var owner = mock(Client.class);
        var player = player(owner);
        var special = new Skill(ReincarnationSkills.SKILL);
        var ordinary = new Skill(100);
        player.getEditableSkills().put(special, new SkillEntry((byte) 1, 1, -1));
        var before = player.getSkills();
        try (var db = mockStatic(DatabaseConnection.class)) {
            db.when(DatabaseConnection::getConnection).thenThrow(new SQLException());
            player.revokeReincarnationSkill(special);
            assertFalse(player.getSkills().containsKey(special));
            assertTrue(before.containsKey(special));
            var packet = ArgumentCaptor.forClass(Packet.class);
            verify(owner).sendPacket(packet.capture());
            assertArrayEquals(PacketCreator.updateSkill(special.getId(), 0, 0, -1).getBytes(), packet.getValue().getBytes());
            player.changeSkillLevel(ordinary, (byte) 0, 10, -1);
            player.revokeReincarnationSkill(ordinary);
            assertEquals(10, player.getMasterLevel(ordinary));
            assertEquals(0, player.getSkills().get(ordinary).skillLevel);
            clearInvocations(owner);
            player.changeSkillLevel(ordinary, (byte) -1, 0, -1);
            verify(owner).sendPacket(packet.capture());
            assertArrayEquals(PacketCreator.updateSkill(ordinary.getId(), -1, 0, -1).getBytes(), packet.getValue().getBytes());
            assertTrue(player.getSkills().isEmpty());
            db.verify(DatabaseConnection::getConnection, times(2));
        }
    }

    @Test void updatesCanProceedDuringIterationWithoutMutatingAnOlderView() throws Exception {
        var player = player(null);
        var original = new Skill(100);
        player.getEditableSkills().put(original, new SkillEntry((byte) 2, 5, -1));
        var before = player.getSkills();
        var ready = new CountDownLatch(1);
        try (var writer = Executors.newSingleThreadExecutor()) {
            var result = writer.submit(() -> {
                assertTrue(ready.await(5, SECONDS));
                for (int n = 0; n < 100; n++) {
                    player.changeSkillLevel(new Skill(100 + n % 10), (byte) 3, 10, -1);
                }
                return true;
            });
            ready.countDown();
            for (int n = 0; n < 100; n++) {
                for (var row : player.getSkills().entrySet()) assertNotNull(row.getValue());
            }
            assertTrue(result.get(12, SECONDS));
        }
        assertEquals(1, before.size());
        assertEquals(2, before.get(original).skillLevel);
        assertEquals(10, player.getSkills().size());
        assertFalse(player.getSkills().containsKey(original));
        assertThrows(UnsupportedOperationException.class, before::clear);
    }

    private static Character player(Client client) throws Exception {
        var constructor = Character.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        var player = constructor.newInstance();
        var id = Character.class.getDeclaredField("id");
        id.setAccessible(true);
        id.setInt(player, 73);
        var owner = Character.class.getDeclaredField("client");
        owner.setAccessible(true);
        owner.set(player, client);
        return player;
    }
}
