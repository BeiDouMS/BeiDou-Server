package org.gms.server.artisan;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.config.GameConfig;
import org.gms.scripting.event.EventManager;
import org.gms.server.artisan.ArtisanBossHall.Route;
import org.gms.server.artisan.ArtisanLedger.Hunt;
import org.gms.server.expeditions.ExpeditionBossQueryStore;
import org.gms.server.life.MonsterDropEntry;
import org.gms.server.maps.MapleMap;
import org.gms.server.maps.Portal;
import org.gms.support.OfflineSkillContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class ArtisanBossHallTest {
    @Test void catalogueAllowsOnlyRealEntryPointsAndNoFieldOrPartyQuestNames() {
        assertEquals(Set.of("BALROG_EASY", "BALROG_NORMAL", "ZAKUM", "HORNTAIL", "PINKBEAN", "SCARGA", "PAPULATUS",
                "LATANICA", "AKAYRUM", "VONBON", "PIERRE", "CQ", "VELLUM"),
                Set.copyOf(Arrays.stream(Route.values()).map(Enum::name).toList()));
        var hunts = EnumSet.noneOf(Hunt.class);
        for (Route r : Route.values()) {
            assertTrue((r.npc > 0) != (r.portal != null));
            assertFalse(r.meets(r.level() - 1, 1));
            assertTrue(r.meets(r.level(), 2));
            if (r.hunt == null) continue;
            assertTrue(hunts.add(r.hunt));
            assertEquals(r.type.getBattleMap(), r.hunt.map);
            assertNotEquals(r.type.getBattleMap(), r.lobby);
            assertEquals(r.hunt.monster, r.mobs[0]);
            assertTrue(r.meets(r.level(), 1));
            if (r != Route.AKAYRUM) {
                assertFalse(r.meets(200, 0));
                assertFalse(r.meets(200, 3));
            }
        }
        assertEquals(EnumSet.allOf(Hunt.class), hunts);
        for (String code : List.of("MANO", "SHOWA", "CWKPQ", "CHAOS_ZAKUM", "DEMIAN", "KREXEL", "8800002")) {
            assertNull(Route.find(code));
            assertEquals(0, ArtisanBossHall.drops(code).length);
            assertEquals(0, ArtisanBossHall.destination(null, code));
        }
    }

    @Test void treasureMobsOnlyExpandTheRewardList() {
        assertArrayEquals(new int[]{8900100, 8900103}, Route.PIERRE.mobs);
        assertArrayEquals(new int[]{8920100, 8920106}, Route.CQ.mobs);
        for (Route r : Route.values()) {
            if (r.hunt == null) continue;
            assertEquals(r.type.getFinalMob(), r.hunt.monster);
            if (r != Route.PIERRE && r != Route.CQ) assertEquals(1, r.mobs.length);
        }
    }

    @Test void liveUsageIsCharacterSpecificAndZeroCannotBecomeUnlimited() {
        assertEquals(-2, ArtisanBossHall.remaining(-2, 4));
        assertEquals(-1, ArtisanBossHall.remaining(-1, 4));
        assertEquals(0, ArtisanBossHall.remaining(0, 4));
        assertEquals(1, ArtisanBossHall.remaining(2, 1));
        assertEquals(0, ArtisanBossHall.remaining(2, 4));
        var player = mock(Character.class);
        var client = mock(Client.class);
        var event = mock(EventManager.class);
        when(player.getClient()).thenReturn(client);
        when(client.getPlayer()).thenReturn(player);
        when(player.getId()).thenReturn(47);
        when(player.getAccountId()).thenReturn(7);
        when(player.isLoggedInWorld()).thenReturn(true);
        when(player.isAlive()).thenReturn(true);
        when(player.getMapId()).thenReturn(910001000);
        when(player.getLevel()).thenReturn(150);
        when(client.getEventManager("ZakumBattle")).thenReturn(event);
        when(event.getName()).thenReturn("ZakumBattle");
        try (var config = mockStatic(GameConfig.class);
             var store = mockStatic(ExpeditionBossQueryStore.class)) {
            config.when(() -> GameConfig.getServerBoolean("use_enable_daily_expeditions")).thenReturn(true);
            store.when(() -> ExpeditionBossQueryStore.queryUsage(null, "ZAKUM", 47, null, false, 0, 1))
                    .thenReturn(List.of(new ExpeditionBossQueryStore.UsageRow(47, "P", "ZAKUM", false, 2, 2)));
            assertArrayEquals(new int[]{50, 6, 30, 2, 0, 1, 0, 0, 0}, ArtisanBossHall.inspect(player, "ZAKUM"));
            assertEquals(0, ArtisanBossHall.destination(player, "ZAKUM"));
            verify(player, never()).getWarpMap(anyInt());
            config.when(() -> GameConfig.getServerBoolean("use_enable_daily_expeditions")).thenReturn(false);
            var gate = mock(MapleMap.class);
            var portal = mock(Portal.class);
            when(player.getWarpMap(211042300)).thenReturn(gate);
            when(gate.getId()).thenReturn(211042300);
            when(gate.getPortal(0)).thenReturn(mock(Portal.class));
            when(gate.getPortal(7)).thenReturn(portal);
            assertEquals(0, ArtisanBossHall.destination(player, "ZAKUM"));
            when(portal.getScriptName()).thenReturn("Zakum05");
            assertEquals(211042300, ArtisanBossHall.destination(player, "ZAKUM"));
            when(player.getMapId()).thenReturn(211042300);
            assertEquals(0, ArtisanBossHall.destination(player, "ZAKUM"));
        }
    }

    @Test void previewCombinesOriginalChestAndSupplementWithoutWritingDailyClaim() {
        IntFunction<List<MonsterDropEntry>> query = id -> switch (id) {
            case 8900100 -> List.of(
                    new MonsterDropEntry(2433446, 70, 1, 1, (short) 0),
                    new MonsterDropEntry(1000001, 70, 1, 1, (short) 0));
            case 8900103 -> List.of(new MonsterDropEntry(1000002, 70, 1, 1, (short) 0));
            default -> List.of();
        };
        assertArrayEquals(new int[]{1000001, 1000002, 2433446, 2435719, 2590004},
                ArtisanBossHall.drops("PIERRE", query));
        assertArrayEquals(new int[]{2431710, 2435719, 2590004}, ArtisanBossHall.drops("ZAKUM", query));
        assertArrayEquals(new int[0], ArtisanBossHall.drops("SCARGA", query));
    }

    @Test void onlyPositiveNonQuestDropsAndNoDuplicates() {
        assertArrayEquals(new int[]{1000000}, ArtisanBossHall.items(List.of(
                new MonsterDropEntry(1000000, 3, 1, 1, (short) 0),
                new MonsterDropEntry(1000000, 9, 1, 1, (short) -1),
                new MonsterDropEntry(0, 1, 1, 1, (short) 0),
                new MonsterDropEntry(1000001, 0, 1, 1, (short) 0),
                new MonsterDropEntry(1000002, 90, 1, 1, (short) 15))));
    }
}
