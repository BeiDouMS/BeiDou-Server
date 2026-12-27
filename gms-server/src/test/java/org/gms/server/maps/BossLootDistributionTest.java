package org.gms.server.maps;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.constants.id.MobId;
import org.gms.scripting.event.EventInstanceManager;
import org.gms.scripting.event.EventManager;
import org.gms.server.expeditions.Expedition;
import org.gms.server.expeditions.ExpeditionType;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterDropEntry;
import org.gms.server.life.MonsterGlobalDropEntry;
import org.gms.service.BossDropPolicy;
import org.gms.service.BossDropPolicy.Mode;
import org.gms.service.BossDropPolicy.Rule;
import org.gms.support.OfflineGameContext;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.awt.Point;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class BossLootDistributionTest {
    private final MapleMap field = mock(MapleMap.class);
    private final Monster boss = mock(Monster.class);
    private final Character owner = player(11);
    private final Character other = player(12);

    private Character player(int cid) {
        Character chr = mock(Character.class);
        when(chr.getId()).thenReturn(cid);
        when(chr.getName()).thenReturn("C" + cid);
        when(chr.getPartyId()).thenReturn(-1);
        when(chr.getMap()).thenReturn(field);
        when(chr.isLoggedInWorld()).thenReturn(true);
        when(chr.getAreaInfos()).thenReturn(new HashMap<>());
        return chr;
    }

    static MonsterDropEntry drop(int item) {
        return new MonsterDropEntry(item, 1_000_000, 1, 1, (short) 0);
    }

    @Test void wildRequiresRealDamageAndCurrentPresenceButNotAParty() {
        Character idle = player(13), offline = player(14), leaving = player(15), moved = player(16);
        when(field.getMapPlayers()).thenReturn(Map.of(11, owner, 12, other, 13, idle, 14, offline, 15, leaving, 16, moved));
        when(boss.getTakenDamageSnapshot()).thenReturn(Map.of(11, 4_000_000_000L, 12, 1L, 13, 0L, 14, 10L, 15, 5L, 16, 8L, 17, 9L));
        when(offline.isLoggedInWorld()).thenReturn(false);
        when(leaving.isChangingMaps()).thenReturn(true);
        when(moved.getMap()).thenReturn(null);
        assertEquals(Set.of(owner, other), Set.copyOf(BossLootDistribution.contributors(field, boss, owner)));
        when(boss.getTakenDamageSnapshot()).thenReturn(Map.of());
        assertTrue(BossLootDistribution.contributors(field, boss, owner).isEmpty());
        when(boss.getId()).thenReturn(MobId.HORNTAIL);
        assertTrue(BossLootDistribution.contributors(field, boss, owner).isEmpty());
        when(field.isHorntailDefeated()).thenReturn(true);
        assertEquals(List.of(owner), BossLootDistribution.contributors(field, boss, owner));
    }

    @Test void priorQueenPhaseCountsOnlyForTheFinalBodyAndCurrentInstanceMembers() {
        var event = mock(EventInstanceManager.class);
        var old = mock(Monster.class);
        when(field.getMapPlayers()).thenReturn(Map.of(11, owner, 12, other));
        when(field.getId()).thenReturn(105200311);
        when(field.getEventInstance()).thenReturn(event);
        when(owner.getEventInstance()).thenReturn(event);
        when(other.getEventInstance()).thenReturn(event);
        when(event.getPlayerById(11)).thenReturn(owner);
        when(event.getPlayerById(12)).thenReturn(other);
        var run = new Expedition(owner, ExpeditionType.CQ, false, 1, 6);
        when(old.getMap()).thenReturn(field);
        when(old.getId()).thenReturn(8920101);
        when(old.getObjectId()).thenReturn(42);
        when(old.getTakenDamageSnapshot()).thenReturn(Map.of(12, 500L));
        run.recordPhase(event, old, true);
        run.recordPhase(event, old, true);
        when(boss.getMap()).thenReturn(field);
        when(boss.getId()).thenReturn(8920100);
        when(boss.getObjectId()).thenReturn(43);
        when(boss.getTakenDamageSnapshot()).thenReturn(Map.of(11, 100L));
        assertEquals(Map.of(11, 100L, 12, 500L), run.bossDropContributions(boss));
        when(event.bossDropContributions(boss)).thenAnswer(inv -> run.bossDropContributions(boss));
        assertEquals(Set.of(owner, other), Set.copyOf(BossLootDistribution.contributors(field, boss, owner)));
        when(event.getPlayerById(12)).thenReturn(null);
        assertEquals(List.of(owner), BossLootDistribution.contributors(field, boss, owner));
        when(boss.getId()).thenReturn(8920102);
        assertEquals(Map.of(11, 100L), run.bossDropContributions(boss));
    }

    @ParameterizedTest
    @CsvSource({
            "PIERRE,105200211,8900100,2,8900103,SHARED",
            "PIERRE,105200211,8900100,2,8900103,INDEPENDENT",
            "PIERRE,105200211,8900100,2,8900103,MIXED",
            "CQ,105200311,8920100,3,8920106,SHARED",
            "CQ,105200311,8920100,3,8920106,INDEPENDENT",
            "CQ,105200311,8920100,3,8920106,MIXED"
    })
    void scriptedFormsKeepContributionButOnlyBodyAndChestMayRoll(
            ExpeditionType type, int mapId, int body, int forms, int reward, Mode mode) {
        var event = mock(EventInstanceManager.class);
        var manager = mock(EventManager.class);
        var run = new Expedition(owner, type, false, 1, 6);
        var chest = BossRewardChest.forMap(mapId);
        var rule = new Rule(mode, Set.of(), Set.of());
        when(field.getId()).thenReturn(mapId);
        when(field.getMapPlayers()).thenReturn(Map.of(11, owner, 12, other));
        when(field.getEventInstance()).thenReturn(event);
        when(event.getEm()).thenReturn(manager);
        when(manager.getName()).thenReturn(type.name() + "Battle");
        when(event.getTimeLeft()).thenReturn(60_000L);
        for (var player : List.of(owner, other)) {
            when(player.getEventInstance()).thenReturn(event);
            when(event.getPlayerById(player.getId())).thenReturn(player);
        }
        when(boss.getMap()).thenReturn(field);
        when(boss.getId()).thenReturn(body);
        when(boss.getObjectId()).thenReturn(20);
        when(boss.getTakenDamageSnapshot()).thenReturn(Map.of(11, 1L));
        when(event.bossDropContributions(boss)).thenAnswer(inv -> run.bossDropContributions(boss));
        try (var policy = mockStatic(BossDropPolicy.class)) {
            policy.when(() -> BossDropPolicy.resolve(body, mapId)).thenReturn(rule);
            for (int i = 1; i <= forms; i++) {
                var phase = mock(Monster.class);
                when(phase.getMap()).thenReturn(field);
                when(phase.getId()).thenReturn(body + i);
                when(phase.getObjectId()).thenReturn(i);
                when(phase.getTakenDamageSnapshot()).thenReturn(Map.of(12, 50L));
                assertNull(BossLootDistribution.resolve(field, phase, other, chest));
                run.recordPhase(event, phase, true);
            }
            policy.verifyNoInteractions();
            assertEquals(Map.of(11, 1L, 12, 50L * forms), run.bossDropContributions(boss));
            var kill = BossLootDistribution.resolve(field, boss, owner, chest);
            assertEquals(rule, kill.rule());
            assertEquals(mode == Mode.SHARED ? Set.of() : Set.of(owner, other), Set.copyOf(kill.players()));
            when(event.isEventCleared()).thenReturn(true);
            assertNull(BossLootDistribution.resolve(field, boss, owner, chest));
            var box = mock(Monster.class);
            when(box.getId()).thenReturn(reward);
            var opened = BossLootDistribution.resolve(field, box, other, chest);
            assertEquals(rule, opened.rule());
            assertEquals(Set.copyOf(kill.players()), Set.copyOf(opened.players()));
            assertNull(BossLootDistribution.resolve(field, box, other, chest));
            var material = drop(4009495);
            var hat = drop(type == ExpeditionType.PIERRE ? 1003715 : 1003717);
            var plan = BossLootDistribution.plan(opened.rule(), mapId, reward, other, opened.players(),
                    List.of(material, hat), List.of(), false, false);
            assertEquals(switch (mode) {
                case SHARED -> List.of(material, hat);
                case INDEPENDENT -> List.of();
                case MIXED -> List.of(hat);
            }, plan.shared().local());
            assertEquals(mode == Mode.SHARED ? 0 : 2, plan.personal().size());
            for (var pool : plan.personal()) {
                assertEquals(mode == Mode.MIXED ? List.of(material) : List.of(material, hat), pool.local());
            }
        }
    }

    @Test void scriptedFormsDoNotSuppressOtherBattlesOrOtherMonsters() {
        var event = mock(EventInstanceManager.class);
        var manager = mock(EventManager.class);
        when(field.getEventInstance()).thenReturn(event);
        when(event.getEm()).thenReturn(manager);
        when(manager.getName()).thenReturn("OtherBattle");
        when(boss.getId()).thenReturn(8900101);
        var pierre = BossRewardChest.forMap(105200211);
        assertNotNull(BossLootDistribution.resolve(field, boss, owner, pierre));
        when(manager.getName()).thenReturn("PIERREBattle");
        assertNotNull(BossLootDistribution.resolve(field, boss, owner, null));
        assertNotNull(BossLootDistribution.resolve(field, boss, owner, BossRewardChest.forMap(105200311)));
        when(boss.getId()).thenReturn(8920101);
        assertNotNull(BossLootDistribution.resolve(field, boss, owner, pierre));
        when(manager.getName()).thenReturn("BalrogBattle");
        when(boss.getId()).thenReturn(8830001);
        assertNotNull(BossLootDistribution.resolve(field, boss, owner, BossRewardChest.forMap(105100300)));
    }

    @Test void allFourRewardFormsInheritTheirClearedBattleAndNeverPayTheChestOpenerAlone() {
        int[][] routes = {{105100300, 8830000, 8830003}, {105100400, 8830007, 8830010},
                {105200211, 8900100, 8900103}, {105200311, 8920100, 8920106}};
        String[] scripts = {"BalrogBattle", "BalrogBattle_Easy", "PIERREBattle", "CQBattle"};
        assertNull(BossRewardChest.forMap(105200000));
        for (int i = 0; i < routes.length; i++) {
            int mapId = routes[i][0], finalId = routes[i][1], rewardId = routes[i][2];
            var event = mock(EventInstanceManager.class);
            var manager = mock(EventManager.class);
            var chest = BossRewardChest.forMap(mapId);
            var reward = mock(Monster.class);
            var opener = player(13);
            when(field.getId()).thenReturn(mapId);
            when(field.getEventInstance()).thenReturn(event);
            when(field.getMapPlayers()).thenReturn(Map.of(11, owner, 12, other, 13, opener));
            when(boss.getId()).thenReturn(finalId);
            when(reward.getId()).thenReturn(rewardId);
            when(event.getEm()).thenReturn(manager);
            when(event.getTimeLeft()).thenReturn(60_000L);
            when(event.bossDropContributions(boss)).thenReturn(Map.of(11, 10L, 12, 20L));
            for (var player : List.of(owner, other, opener)) {
                when(player.getEventInstance()).thenReturn(event);
                when(event.getPlayerById(player.getId())).thenReturn(player);
            }
            when(manager.getName()).thenReturn("OtherBattle");
            assertFalse(chest.matches(event, rewardId));
            when(manager.getName()).thenReturn(scripts[i]);
            try (var policy = mockStatic(BossDropPolicy.class)) {
                policy.when(() -> BossDropPolicy.resolve(finalId, mapId)).thenReturn(Rule.independent());
                var first = BossLootDistribution.resolve(field, boss, owner, chest);
                assertEquals(Set.of(owner, other), Set.copyOf(first.players()));
                assertNull(BossLootDistribution.resolve(field, reward, opener, chest));
                assertNull(chest.consume(mock(EventInstanceManager.class)));
                when(event.isEventCleared()).thenReturn(true);
                when(event.getPlayerById(12)).thenReturn(null);
                var opened = BossLootDistribution.resolve(field, reward, opener, chest);
                assertEquals(first.rule(), opened.rule());
                assertEquals(List.of(owner), opened.players());
                assertNull(BossLootDistribution.resolve(field, reward, opener, chest));
                policy.verify(() -> BossDropPolicy.resolve(finalId, mapId), times(1));
                policy.verifyNoMoreInteractions();
            }
        }
    }

    @Test void concurrentChestOpensConsumeOnlyOneSnapshot() throws Exception {
        var event = mock(EventInstanceManager.class);
        when(event.getTimeLeft()).thenReturn(1L);
        var chest = BossRewardChest.forMap(105200311);
        assertTrue(chest.capture(event, Rule.independent(), List.of(owner, other)));
        assertFalse(chest.capture(event, Rule.shared(), List.of(owner)));
        when(event.isEventCleared()).thenReturn(true);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> attempt = () -> chest.consume(event) != null;
            var results = pool.invokeAll(List.of(attempt, attempt));
            assertNotEquals(results.getFirst().get(), results.getLast().get());
        }
    }

    @Test void mixedPartitionsLocalGlobalMesosAndQuestWithoutSharingMutableLists() {
        var gear = drop(1000000);
        var meso = drop(0);
        var forcedShared = drop(4000001);
        var quest = new MonsterDropEntry(4000002, 1_000_000, 1, 1, (short) 31);
        var global = new MonsterGlobalDropEntry(4000003, 1_000_000, -1, 1, 1, (short) 0);
        var globalGear = new MonsterGlobalDropEntry(1000001, 1_000_000, -1, 1, 1, (short) 0);
        when(other.needQuestItem(31, 4000002)).thenReturn(true);
        var plan = BossLootDistribution.plan(Rule.mixed(Set.of(0), Set.of(4000001)), 1, 2, owner, List.of(owner, other),
                List.of(gear, meso, forcedShared, quest), List.of(global, globalGear), true, false);
        assertEquals(List.of(gear, forcedShared), plan.shared().local());
        assertEquals(List.of(globalGear), plan.shared().global());
        assertEquals(2, plan.personal().size());
        assertEquals(List.of(meso), plan.personal().getFirst().local());
        assertEquals(List.of(meso, quest), plan.personal().getLast().local());
        plan.personal().getFirst().global().clear();
        assertEquals(List.of(global), plan.personal().getLast().global());
    }

    @Test void independentQuantityIsPerCharacterAndGlobalAloneDoesNotSeedEmptyBosses() {
        var gear = new MonsterDropEntry(1000000, 1_000_000, 3, 3, (short) 0);
        var global = new MonsterGlobalDropEntry(4000003, 1_000_000, -1, 1, 1, (short) 0);
        var plan = BossLootDistribution.plan(Rule.independent(), 1, 2, owner, List.of(owner, other),
                List.of(gear), List.of(global), false, true);
        assertTrue(plan.shared().local().isEmpty());
        assertTrue(plan.shared().global().isEmpty());
        assertEquals(2, plan.personal().size());
        for (var pool : plan.personal()) {
            assertEquals(List.of(gear, gear, gear), pool.local());
            assertEquals(List.of(global), pool.global());
        }
        var empty = BossLootDistribution.plan(Rule.independent(), 1, 2, owner, List.of(owner), List.of(), List.of(global), false, false);
        assertTrue(empty.personal().isEmpty());
    }

    @Test void mixedDailyBonusIsClaimedAtMostOncePerParticipantAndSkipsFullySharedNonowners() {
        var original = drop(2435719);
        var mixed = Rule.mixed(Set.of(), Set.of(2590004));
        var players = List.of(owner, other);
        var first = BossLootDistribution.plan(mixed, 105200111, 8910100, owner, players, List.of(original), List.of(), false, false);
        assertEquals(List.of(2590004), first.shared().local().stream().map(e -> e.itemId).toList());
        for (var pool : first.personal()) {
            assertEquals(List.of(2435719, 2433515), pool.local().stream().map(e -> e.itemId).toList());
        }
        var second = BossLootDistribution.plan(mixed, 105200111, 8910100, owner, players, List.of(original), List.of(), false, false);
        assertTrue(second.shared().local().isEmpty());
        for (var pool : second.personal()) assertEquals(List.of(original), pool.local());
        var shared = Rule.mixed(Set.of(), Set.of(2433446, 2590004, 2435719));
        var before = Map.copyOf(other.getAreaInfos());
        var nextBoss = BossLootDistribution.plan(shared, 105200211, 8900100, owner, players, List.of(), List.of(), false, false);
        assertEquals(3, nextBoss.shared().local().size());
        assertTrue(nextBoss.personal().isEmpty());
        assertEquals(before, other.getAreaInfos());
    }

    @Test void privateLootDoesNotBecomePublicAfterTimeoutOrPartyChangesAndUses083WireType() {
        Client stranger = mock(Client.class);
        when(stranger.getPlayer()).thenReturn(other);
        when(owner.getPartyId()).thenReturn(3);
        when(other.getPartyId()).thenReturn(3);
        when(other.isPartyMember(11)).thenReturn(true);
        MapItem drop = new MapItem(200, new Point(), boss, owner, null, MapItem.PERSONAL_BOSS, false);
        drop.setDropTime(System.currentTimeMillis() - 120_000);
        drop.lockItem();
        try {
            drop.setPartyOwnerIdLocked(3);
            drop.setPartyOwnerId(3);
            assertEquals(-1, drop.getPartyOwnerId());
            assertEquals(11, drop.getClientsideOwnerId());
            assertFalse(drop.hasExpiredOwnershipTime());
            assertFalse(drop.isFFADrop());
            assertFalse(drop.canBePickedBy(other));
            assertTrue(drop.canBePickedBy(owner));
            assertFalse(drop.hasClientsideOwnership(other));
            assertEquals(2, PacketCreator.dropItemFromMapObject(owner, drop, null, new Point(), (byte) 2).getBytes()[16]);
        } finally {
            drop.unlockItem();
        }
        drop.sendSpawnData(stranger);
        drop.sendDestroyData(stranger);
        verify(stranger, never()).sendPacket(any());
    }
}
