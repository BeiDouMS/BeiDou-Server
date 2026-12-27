package org.gms.server.maps;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.command.commands.gm4.ForceVacCommand;
import org.gms.client.inventory.Pet;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.config.GameConfig;
import org.gms.manager.ServerManager;
import org.gms.net.server.Server;
import org.gms.net.server.channel.handlers.PetLootHandler;
import org.gms.server.ItemInformationProvider;
import org.gms.server.life.Monster;
import org.gms.service.BossDropPolicy.Rule;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedStatic;
import org.springframework.context.ApplicationContext;

import java.awt.Point;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.gms.server.maps.BossLootDistributionTest.drop;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 实际地图队列、掉落包、过期和角色拾取。外部依赖仅模拟服务时钟、配置和装备数据，不访问数据库。 */
@ExtendWith(OfflineGameContext.class)
class BossLootSettlementTest {
    private final Monster mob = mock(Monster.class);
    private MockedStatic<Server> servers;
    private MockedStatic<GameConfig> config;
    private MockedStatic<ItemInformationProvider> catalog;
    private Server server;
    private MapleMap field;
    private Character first;
    private Character second;

    @BeforeEach void setup() throws Exception {
        try (var services = mockStatic(ServerManager.class)) {
            ApplicationContext context = mock(ApplicationContext.class);
            services.when(ServerManager::getApplicationContext).thenReturn(context);
            server = mock(Server.class);
            servers = mockStatic(Server.class);
        }
        servers.when(Server::getInstance).thenReturn(server);
        when(server.getCurrentTime()).thenReturn(System.currentTimeMillis() - 1000L);
        config = mockStatic(GameConfig.class);
        config.when(() -> GameConfig.getServerLong("item_expire_time")).thenReturn(120_000L);
        config.when(() -> GameConfig.getServerInt("item_limit_on_map")).thenReturn(10);
        var items = mock(ItemInformationProvider.class);
        catalog = mockStatic(ItemInformationProvider.class);
        catalog.when(ItemInformationProvider::getInstance).thenReturn(items);
        field = spy(new MapleMap(1234, 0, 1, 1234, 1));
        doAnswer(inv -> new Point(inv.<Point>getArgument(0))).when(field).calcDropPos(any(), any());
        when(mob.getPosition()).thenReturn(new Point());
        when(mob.isBoss()).thenReturn(true);
        first = addPlayer(21);
        second = addPlayer(22);
    }

    @AfterEach void closeMocks() {
        if (catalog != null) catalog.close();
        if (config != null) config.close();
        if (servers != null) servers.close();
    }

    @SuppressWarnings("unchecked")
    private Character addPlayer(int id) throws Exception {
        Character chr = mock(Character.class);
        Client client = mock(Client.class);
        when(chr.getId()).thenReturn(id);
        when(chr.getMap()).thenReturn(field);
        when(chr.getMapId()).thenReturn(1234);
        when(chr.getPartyId()).thenReturn(5);
        when(chr.isAlive()).thenReturn(true);
        when(chr.isLoggedInWorld()).thenReturn(true);
        when(chr.getPosition()).thenReturn(new Point());
        when(chr.getVisibleMapObjects()).thenReturn(new MapObject[0]);
        when(chr.needQuestItem(anyInt(), anyInt())).thenReturn(true);
        when(chr.getCardRate(anyInt())).thenReturn(1f);
        when(chr.getBossDropRate()).thenReturn(1f);
        when(chr.getMesoRate()).thenReturn(1f);
        when(chr.getClient()).thenReturn(client);
        when(client.getPlayer()).thenReturn(chr);
        var players = MapleMap.class.getDeclaredField("characters");
        players.setAccessible(true);
        ((Collection<Character>) players.get(field)).add(chr);
        var busy = Character.class.getDeclaredField("petPickupBusy");
        busy.setAccessible(true);
        busy.set(chr, new AtomicBoolean());
        doCallRealMethod().when(chr).pickupItem(any(MapObject.class));
        doCallRealMethod().when(chr).pickupPetItem(any(MapItem.class), anyByte(), anyInt());
        return chr;
    }

    private List<MapItem> drops() {
        return field.getMapObjects().stream().filter(MapItem.class::isInstance).map(MapItem.class::cast).toList();
    }

    private void flushQueue() throws Exception {
        var method = MapleMap.class.getDeclaredMethod("spawnMobItemDrops");
        method.setAccessible(true);
        method.invoke(field);
    }

    @Test void delayedMixedRollRunsOnceAndDoesNotSendPrivateLootToOtherPlayers() throws Exception {
        config.when(() -> GameConfig.getServerBoolean("use_spawn_loot_on_animation")).thenReturn(true);
        var spectator = addPlayer(23);
        var plan = BossLootDistribution.plan(Rule.mixed(Set.of(), Set.of(4000000)), 1234, 2, first,
                List.of(first, second), List.of(drop(4000000), drop(4000001)), List.of(), false, false);
        field.scheduleBossLoot(mob, 0, (byte) 3, plan);
        assertTrue(drops().isEmpty());
        when(server.getCurrentTime()).thenReturn(System.currentTimeMillis());
        flushQueue();
        flushQueue();
        assertEquals(3, drops().size());
        assertEquals(1, field.getDroppedItemCount());
        assertEquals(2, drops().stream().filter(MapItem::isPersonal).count());
        for (MapItem drop : drops()) {
            if (drop.isPersonal()) {
                assertEquals(40, drop.getPosition().x);
                Character owner = drop.getOwnerId() == 21 ? first : second;
                verify(owner).addVisibleMapObject(drop);
                verify(owner == first ? second : first, never()).addVisibleMapObject(drop);
                verify(spectator, never()).addVisibleMapObject(drop);
            } else {
                assertEquals(4000000, drop.getItemId());
                assertTrue(drop.isFFADrop());
                verify(spectator).addVisibleMapObject(drop);
            }
        }
        verify(spectator.getClient()).sendPacket(any());
        field.movePlayer(spectator, new Point());
        verify(spectator.getClient(), times(2)).sendPacket(any());
        assertTrue(field.updatePlayerItemDropsToParty(5, 21, List.of(first, second), null)
                .stream().noneMatch(MapItem::isPersonal));
    }

    @Test void personalRollRespectsEachCharactersRate() {
        when(first.getBossDropRate()).thenReturn(0f);
        when(second.getBossDropRate()).thenReturn(2f);
        var plan = BossLootDistribution.plan(Rule.independent(), 1234, 2, first,
                List.of(first, second), List.of(drop(4000001)), List.of(), false, false);
        field.scheduleBossLoot(mob, 0, (byte) 2, plan);
        assertEquals(1, drops().size());
        assertEquals(22, drops().getFirst().getOwnerId());
        verify(first.getClient(), never()).sendPacket(any());
        verify(second.getClient()).sendPacket(any());
    }

    @Test void personalMesosSettleOnceToOwnerViaManualAndPetEvenInParty() {
        var pet = mock(Pet.class);
        when(pet.isSummoned()).thenReturn(true);
        when(pet.getUniqueId()).thenReturn(13);
        when(first.getPet(0)).thenReturn(pet);
        when(second.getPet(0)).thenReturn(pet);
        try (var pets = mockStatic(PetLootHandler.class)) {
            pets.when(() -> PetLootHandler.canSettle(any(), any(), anyByte(), any())).thenReturn(true);
            for (boolean byPet : new boolean[]{true, false}) {
                field.spawnMesoDrop(701, new Point(), mob, first, false, MapItem.PERSONAL_BOSS);
                var drop = drops().getFirst();
                second.pickupItem(drop);
                second.pickupPetItem(drop, (byte) 0, 13);
                assertFalse(drop.isPickedUp());
                if (byPet) first.pickupPetItem(drop, (byte) 0, 13);
                else first.pickupItem(drop);
                first.pickupItem(drop);
                assertTrue(drop.isPickedUp());
                assertTrue(drops().isEmpty());
                assertFalse(field.isCurrentPetDrop(drop));
            }
        }
        verify(first, times(2)).gainMeso(701, true, true, false);
        verify(first, never()).getPartyMembersOnSameMap();
        verify(second, never()).gainMeso(anyInt(), anyBoolean(), anyBoolean(), anyBoolean());
    }

    @Test void forceVacSkipsAllPrivateDropsAndLeavesPublicItemsWhenInventoryCannotAcceptThem() {
        var command = new ForceVacCommand();
        var plan = BossLootDistribution.plan(Rule.mixed(Set.of(), Set.of(4000000)), 1234, 2, first,
                List.of(first, second), List.of(drop(4000000), drop(4000001)), List.of(), false, false);
        field.scheduleBossLoot(mob, 0, (byte) 2, plan);
        try (var inventory = mockStatic(InventoryManipulator.class)) {
            command.execute(first.getClient(), new String[0]);
            assertEquals(3, drops().size());
            inventory.when(() -> InventoryManipulator.checkSpace(any(), anyInt(), anyInt(), any())).thenReturn(true);
            command.execute(first.getClient(), new String[0]);
            assertEquals(3, drops().size());
            inventory.when(() -> InventoryManipulator.addFromDrop(any(), any(), eq(true))).thenReturn(true);
            command.execute(first.getClient(), new String[0]);
            assertEquals(2, drops().size());
            assertTrue(drops().stream().allMatch(MapItem::isPersonal));
            verify(first, never()).applyConsumeOnPickup(4000001);
        }
    }

    @Test void personalCapacityCannotEvictAnotherPlayerOrPublicLootAndExpiredPickIsRejected() {
        config.when(() -> GameConfig.getServerInt("item_limit_on_map")).thenReturn(1);
        field.spawnMesoDrop(100, new Point(), mob, first, false, (byte) 2);
        field.spawnMesoDrop(101, new Point(), mob, first, false, MapItem.PERSONAL_BOSS);
        field.spawnMesoDrop(102, new Point(), mob, second, false, MapItem.PERSONAL_BOSS);
        field.spawnMesoDrop(103, new Point(), mob, first, false, MapItem.PERSONAL_BOSS);
        assertEquals(List.of(100, 102, 103), drops().stream().map(MapItem::getMeso).sorted().toList());
        assertEquals(1, field.getDroppedItemCount());
        when(server.getCurrentTime()).thenReturn(System.currentTimeMillis() + 130_000L);
        first.pickupItem(drops().stream().filter(item -> item.getMeso() == 103).findFirst().orElseThrow());
        verify(first, never()).gainMeso(anyInt(), anyBoolean(), anyBoolean(), anyBoolean());
        field.clearDrops();
        assertTrue(drops().isEmpty());
        assertEquals(0, field.getDroppedItemCount());
    }
}
