package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.Pet;
import org.gms.client.inventory.PetDataFactory;
import org.gms.client.processor.action.SpawnPetProcessor;
import org.gms.config.GameConfig;
import org.gms.manager.ServerManager;
import org.gms.net.server.PlayerStorage;
import org.gms.net.server.Server;
import org.gms.net.server.world.World;
import org.gms.provider.DataProviderFactory;
import org.gms.server.maps.MapItem;
import org.gms.server.maps.MapleMap;
import org.gms.server.movement.AbsoluteLifeMovement;
import org.gms.support.OfflineSkillContext;
import org.gms.util.I18nUtil;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.context.ApplicationContext;

import java.awt.Point;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class PetLifeCycleTest {
    private static Pet active(int id) {
        var pet = mock(Pet.class);
        when(pet.getUniqueId()).thenReturn(id);
        when(pet.isSummoned()).thenReturn(true);
        return pet;
    }

    @Test
    void pouchMagnetAndFiltersBelongToTheSelectedPet() {
        var owner = mock(Character.class);
        var drop = mock(MapItem.class);
        var potion = mock(Item.class);
        when(drop.getItem()).thenReturn(potion);
        when(drop.getItemId()).thenReturn(2000000);
        when(owner.getExcludedForPet(71)).thenReturn(Set.of(2000000));
        when(owner.getExcludedForPet(82)).thenReturn(Set.of(Integer.MAX_VALUE));
        when(owner.isEquippedPetItemIgnore(anyByte())).thenReturn(true);
        when(owner.isEquippedItemPouch(anyByte())).thenReturn(true);
        assertFalse(PetLootHandler.canCollect(owner, (byte) 0, 71, drop));
        assertTrue(PetLootHandler.canCollect(owner, (byte) 1, 82, drop));
        when(owner.isEquippedPetItemIgnore((byte) 0)).thenReturn(false);
        assertTrue(PetLootHandler.canCollect(owner, (byte) 0, 71, drop));
        when(drop.isPlayerDrop()).thenReturn(true);
        assertFalse(PetLootHandler.canCollect(owner, (byte) 0, 71, drop));
        when(drop.isPlayerDrop()).thenReturn(false);
        when(owner.isEquippedItemPouch((byte) 0)).thenReturn(false);
        assertFalse(PetLootHandler.canCollect(owner, (byte) 0, 71, drop));
        when(drop.getMeso()).thenReturn(300);
        when(drop.getItem()).thenReturn(null);
        assertFalse(PetLootHandler.canCollect(owner, (byte) 0, 71, drop));
        when(owner.isEquippedMesoMagnet(anyByte())).thenReturn(true);
        when(owner.isEquippedPetItemIgnore((byte) 0)).thenReturn(true);
        assertTrue(PetLootHandler.canCollect(owner, (byte) 0, 71, drop));
        assertFalse(PetLootHandler.canCollect(owner, (byte) 1, 82, drop));
        when(owner.isEquippedPetItemIgnore((byte) 1)).thenReturn(false);
        assertTrue(PetLootHandler.canCollect(owner, (byte) 1, 82, drop));
        when(drop.isPlayerDrop()).thenReturn(true);
        assertFalse(PetLootHandler.canCollect(owner, (byte) 1, 82, drop));
    }

    @Test
    void exportingAnEmptyListClearsOnlyThatPetsClientState() {
        var owner = mock(Character.class);
        var client = mock(Client.class);
        var first = active(82);
        var second = active(71);
        when(owner.getId()).thenReturn(9);
        when(owner.getPets()).thenReturn(new Pet[]{first, second, null});
        when(owner.getExcludedForPet(71)).thenReturn(Set.of(2000000));
        when(owner.getExcludedForPet(82)).thenReturn(Set.of());
        doCallRealMethod().when(owner).exportExcludedItems(client);
        try (var packets = mockStatic(PacketCreator.class)) {
            owner.exportExcludedItems(client);
            packets.verify(() -> PacketCreator.loadExceptionList(9, 82, (byte) 0, List.of()));
            packets.verify(() -> PacketCreator.loadExceptionList(9, 71, (byte) 1, List.of(2000000)));
        }
    }

    @Test
    void emptyCashSlotOrFourthPetDoesNotSetSummonedOrSave() {
        var owner = mock(Character.class);
        var client = mock(Client.class);
        var cash = mock(Inventory.class);
        var fourth = mock(Pet.class);
        var item = mock(Item.class);
        var third = active(3);
        var skill = new Skill(8);
        when(client.tryacquireClient()).thenReturn(true);
        when(client.getPlayer()).thenReturn(owner);
        when(owner.getInventory(InventoryType.CASH)).thenReturn(cash);
        when(owner.getPet(2)).thenReturn(third);
        when(owner.getPetIndex(fourth)).thenReturn((byte) -1);
        when(owner.getSkillLevel(skill)).thenReturn((byte) 1);
        when(item.getPet()).thenReturn(fourth);
        when(fourth.getItemId()).thenReturn(5000000);
        when(cash.getItem((short) 2)).thenReturn(item);
        try (var data = mockStatic(DataProviderFactory.class); var skills = mockStatic(SkillFactory.class)) {
            skills.when(() -> SkillFactory.getSkill(8)).thenReturn(skill);
            SpawnPetProcessor.processSpawnPet(client, (byte) 1, false);
            SpawnPetProcessor.processSpawnPet(client, (byte) 2, true);
            verify(client, times(2)).releaseClient();
            verify(owner, never()).shiftPetsRight();
            verify(owner, never()).addPet(fourth);
            verify(fourth, never()).setSummoned(true);
            verify(fourth, never()).saveToDb();
        }
    }

    @Test
    void removingThreePetsDoesNotSkipTheMiddleOne() {
        var owner = mock(Character.class);
        var pets = new Pet[]{active(1), active(2), active(3)};
        when(owner.getPets()).thenReturn(pets);
        doCallRealMethod().when(owner).unEquipAllPets();
        owner.unEquipAllPets();
        for (var pet : pets) verify(owner).unEquipPet(pet, true);
    }

    @Test
    void mapWithoutFootholdsDoesNotMoveTheOwnerAndNextMovementUpdatesGround() {
        var pet = active(21);
        var map = mock(MapleMap.class);
        var spawn = new Point(10, 40);
        doCallRealMethod().when(map).positionPet(pet, spawn);
        map.positionPet(pet, spawn);
        assertEquals(new Point(10, 40), spawn);
        verify(pet).setPos(new Point(10, 26));
        verify(pet).setFh(0);
        var movement = new AbsoluteLifeMovement(0, new Point(30, 34), 100, 2);
        movement.setFh(51);
        doCallRealMethod().when(pet).updatePosition(anyList());
        pet.updatePosition(List.of(movement));
        verify(pet).setPos(new Point(30, 34));
        verify(pet).setFh(51);
        verify(pet).setStance(2);
    }

    @Test
    void portalAllowsOnlyTheExpectedReturnToOwner() {
        var owner = mock(Character.class);
        Point old = new Point(-10, 200);
        Point next = new Point(1050, -200);
        when(owner.getPosition()).thenReturn(new Point(1000, -220));
        assertTrue(MovePetHandler.canFollow(owner, old, new Point(590, 200)));
        assertFalse(MovePetHandler.canFollow(owner, old, next));
        when(owner.getPetLootTeleportBeforePos()).thenReturn(new Point(0, 200));
        assertTrue(MovePetHandler.canFollow(owner, old, next));
        assertFalse(MovePetHandler.canFollow(owner, old, new Point(1450, -200)));
        assertFalse(MovePetHandler.canFollow(owner, new Point(-560, 200), next));
    }

    @Test
    void hungerDismissalAndOrdinaryTickBothRefreshTheCurrentCashItem() {
        try (var data = mockStatic(DataProviderFactory.class); var hunger = mockStatic(PetDataFactory.class);
             var messages = mockStatic(I18nUtil.class)) {
            hunger.when(() -> PetDataFactory.getHunger(5000000)).thenReturn(2);
            for (int before : new int[]{7, 8}) {
                var owner = mock(Character.class);
                var cash = mock(Inventory.class);
                var pet = active(71);
                var item = mock(Item.class);
                when(pet.getItemId()).thenReturn(5000000);
                when(pet.getFullness()).thenReturn(before);
                when(pet.getPosition()).thenReturn((short) 1);
                when(owner.getPetIndex(71)).thenReturn((byte) 0);
                when(owner.getPet(0)).thenReturn(pet);
                when(owner.getInventory(InventoryType.CASH)).thenReturn(cash);
                when(cash.findByCashId(71)).thenReturn(item);
                when(item.getPosition()).thenReturn((short) 6);
                when(item.getPetId()).thenReturn(71);
                when(item.getPet()).thenReturn(pet);
                doCallRealMethod().when(owner).runPetFullnessSchedule(71);
                owner.runPetFullnessSchedule(71);
                var order = inOrder(owner, pet);
                if (before == 7) {
                    order.verify(pet).setFullness(15);
                    order.verify(owner).unEquipPet(pet, true, true);
                } else {
                    order.verify(pet).setFullness(6);
                    order.verify(pet).saveToDb();
                    verify(owner, never()).unEquipPet(any(), anyBoolean(), anyBoolean());
                }
                order.verify(owner).forceUpdateItem(item);
                verify(cash, never()).getItem(anyShort());

                // 现金栏已换成另一只宠物时，不能把替换物误当成刚刚扣饥饿的宠物。
                when(item.getPetId()).thenReturn(82);
                owner.runPetFullnessSchedule(71);
                verify(owner, times(1)).forceUpdateItem(item);
            }
        }
    }

    @Test
    void leaderReorderKeepsBothTimersAndHungryPetStaysUnregistered() throws Exception {
        var owner = mock(Character.class);
        var pets = new Pet[]{active(71), active(82)};
        when(owner.getId()).thenReturn(77);
        when(owner.isLoggedInWorld()).thenReturn(true);
        when(owner.getPet(anyInt())).thenAnswer(call -> pets[call.<Integer>getArgument(0)]);
        var players = mock(PlayerStorage.class);
        when(players.getCharacterById(77)).thenReturn(owner);
        var world = mock(World.class);
        install(world, "activePetsLock", new ReentrantLock());
        install(world, "activePets", new LinkedHashMap<>());
        when(world.getPlayerStorage()).thenReturn(players);
        doCallRealMethod().when(world).registerPetHunger(eq(owner), anyByte());
        doCallRealMethod().when(world).unregisterPetHunger(eq(owner), anyByte());
        doCallRealMethod().when(world).runPetSchedule();
        doAnswer(call -> {
            world.unregisterPetHunger(owner, (byte) 1);
            return null;
        }).when(owner).runPetFullnessSchedule(71);
        try (var context = mockStatic(ServerManager.class); var settings = mockStatic(GameConfig.class)) {
            var application = mock(ApplicationContext.class);
            context.when(ServerManager::getApplicationContext).thenReturn(application);
            try (var services = mockStatic(Server.class)) {
                var server = mock(Server.class);
                services.when(Server::getInstance).thenReturn(server);
                settings.when(() -> GameConfig.getServerInt("pet_exhaust_count")).thenReturn(1);
                world.registerPetHunger(owner, (byte) 0);
                pets[1] = pets[0];
                pets[0] = active(82);
                world.registerPetHunger(owner, (byte) 0);
                world.runPetSchedule();
                world.runPetSchedule();
                verify(owner).runPetFullnessSchedule(71);
                verify(owner, times(2)).runPetFullnessSchedule(82);
            }
        }
    }

    private static void install(World world, String name, Object value) throws Exception {
        var field = World.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(world, value);
    }
}
