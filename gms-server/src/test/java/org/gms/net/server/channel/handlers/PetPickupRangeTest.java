package org.gms.net.server.channel.handlers;

import java.awt.Point;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.Set;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.Pet;
import org.gms.client.inventory.PetPickupRules;
import org.gms.client.inventory.PetPickupRules.Rule;
import org.gms.manager.ServerManager;
import org.gms.net.packet.InPacket;
import org.gms.net.server.Server;
import org.gms.server.maps.MapleMap;
import org.gms.server.maps.Foothold;
import org.gms.server.maps.FootholdTree;
import org.gms.server.maps.MapItem;
import org.gms.server.movement.AbsoluteLifeMovement;
import org.gms.support.OfflineGameContext;
import org.gms.util.PacketCreator;
import org.springframework.context.ApplicationContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class PetPickupRangeTest {
    @Test
    void switchFiltersExpirationAndPlayerDropsApplyToBothKinds() {
        var owner = mock(Character.class);
        var drop = mock(MapItem.class);
        var potion = mock(Item.class);
        var items = new Rule(true, 1, 250, 30);
        var mesos = new Rule(true, 2, 250, 30);
        when(drop.getItem()).thenReturn(potion);
        when(drop.getItemId()).thenReturn(2000000);
        assertFalse(PetLootHandler.canCollect(owner, (byte) 0, 71, drop));
        assertTrue(PetLootHandler.canCollect(owner, (byte) 0, 71, drop, items));
        assertFalse(PetLootHandler.canCollect(owner, (byte) 0, 71, drop, mesos));
        when(potion.getExpiration()).thenReturn(1L);
        assertFalse(PetLootHandler.canCollect(owner, (byte) 0, 71, drop, items));
        when(potion.getExpiration()).thenReturn(-1L);
        when(owner.getExcludedForPet(71)).thenReturn(Set.of(2000000, Integer.MAX_VALUE));
        when(owner.isEquippedPetItemIgnore((byte) 0)).thenReturn(true);
        assertFalse(PetLootHandler.canCollect(owner, (byte) 0, 71, drop, items));
        when(drop.getMeso()).thenReturn(1);
        assertFalse(PetLootHandler.canCollect(owner, (byte) 0, 71, drop, mesos));
        assertFalse(PetLootHandler.canCollect(owner, (byte) 1, 82, drop, items));
        assertTrue(PetLootHandler.canCollect(owner, (byte) 1, 82, drop, mesos));
        when(drop.isPlayerDrop()).thenReturn(true);
        assertFalse(PetLootHandler.canCollect(owner, (byte) 1, 82, drop, mesos));
    }

    @Test
    void circleAndOrdinaryEquipmentCapsUseThePetFootPointOnly() {
        var owner = mock(Character.class);
        var gear = mock(Inventory.class);
        var equipped = mock(Item.class);
        when(owner.getInventory(InventoryType.EQUIPPED)).thenReturn(gear);
        assertEquals(30, PetPickupRange.radius(owner, PetPickupRules.ORDINARY));
        when(gear.getItem((short) -126)).thenReturn(equipped);
        assertEquals(100, PetPickupRange.radius(owner, PetPickupRules.ORDINARY));
        when(gear.getItem((short) -127)).thenReturn(equipped);
        assertEquals(200, PetPickupRange.radius(owner, PetPickupRules.ORDINARY));
        assertEquals(300, PetPickupRange.radius(owner, new Rule(true, 3, 300, 50)));
        var origin = new Point(0, 0);
        assertTrue(PetPickupRange.contains(origin, new Point(-300, 0), 300, 50));
        assertFalse(PetPickupRange.contains(origin, new Point(-300, 1), 300, 50));
        assertFalse(PetPickupRange.contains(origin, new Point(0, 51), 300, 50));
        assertFalse(PetPickupRange.contains(origin, new Point(301, 0), 300, 50));
    }

    @Test
    void reportsRangeAndPlatformSeparatelyWithoutExpandingTheThirtyPixelCircle() {
        var owner = mock(Character.class);
        var gear = mock(Inventory.class);
        var map = mock(MapleMap.class);
        when(owner.getInventory(InventoryType.EQUIPPED)).thenReturn(gear);
        when(owner.getMap()).thenReturn(map);
        var landing = new Point(438, -85);
        var rule = PetPickupRules.ORDINARY;
        assertEquals(PetLootHandler.PickupResult.RANGE,
                PetLootHandler.distanceRejection(owner, new Point(407, -85), landing, rule));
        assertNull(PetLootHandler.distanceRejection(owner, new Point(408, -85), landing, rule));
        assertEquals(PetLootHandler.PickupResult.RANGE,
                PetLootHandler.distanceRejection(owner, new Point(408, -84), landing, rule));
        assertEquals(PetLootHandler.PickupResult.FLOOR,
                PetLootHandler.distanceRejection(owner, new Point(438, -80), landing, rule));
    }

    @Test
    void aSharedEndpointCanBelongToEitherSegmentButNotAnotherHeight() {
        var left = new Foothold(new Point(0, 0), new Point(50, 0), 11);
        var right = new Foothold(new Point(50, 0), new Point(100, 0), 12);
        for (boolean fromLeft : List.of(true, false)) {
            var tree = mock(FootholdTree.class);
            var pet = new Point(fromLeft ? 30 : 70, -1);
            var target = new Point(50, 0);
            when(tree.findBelow(new Point(50, -2))).thenReturn(fromLeft ? right : left);
            when(tree.findBelow(new Point(pet.x, -3))).thenReturn(fromLeft ? left : right);
            assertTrue(PetPickupRange.sameFloor(tree, pet, target, 50));
            when(tree.findBelow(new Point(50, 18))).thenReturn(
                    new Foothold(new Point(0, 20), new Point(50, 20), 13));
            assertFalse(PetPickupRange.sameFloor(tree, pet, new Point(50, 20), 50));
        }
    }

    @Test
    void rescansTheCurrentStateAtTheSecondDropLockBeforeSettlement() throws Exception {
        for (String change : List.of("rule", "filter", "equipment", "expiry", "range", "uid", "map", "owner")) {
            var owner = mock(Character.class);
            var client = mock(Client.class);
            var packet = mock(InPacket.class);
            var map = mock(MapleMap.class);
            var drop = mock(MapItem.class);
            var item = mock(Item.class);
            var pet = mock(Pet.class);
            var gear = mock(Inventory.class);
            var rules = mock(PetPickupRules.class);
            when(client.getPlayer()).thenReturn(owner);
            when(packet.readInt()).thenReturn(71, 102);
            when(owner.getPetIndex(71)).thenReturn((byte) 0);
            when(owner.getPet(0)).thenReturn(pet);
            when(owner.isAlive()).thenReturn(true);
            when(owner.getMap()).thenReturn(map);
            when(owner.getInventory(InventoryType.EQUIPPED)).thenReturn(gear);
            when(owner.isEquippedItemPouch((byte) 0)).thenReturn(true);
            when(owner.getExcludedForPet(71)).thenReturn(Set.of(2000000));
            when(pet.getUniqueId()).thenReturn(71);
            when(pet.getItemId()).thenReturn(5002360);
            when(pet.getPos()).thenReturn(new Point(0, 0));
            when(pet.isSummoned()).thenReturn(true);
            when(map.getMapObject(102)).thenReturn(drop);
            when(map.isCurrentPetDrop(drop)).thenReturn(true);
            when(drop.getItemId()).thenReturn(2000000);
            when(drop.getPosition()).thenReturn(new Point(20, 0));
            when(drop.getItem()).thenReturn(item);
            when(drop.canBePickedBy(owner)).thenReturn(true);
            when(item.getExpiration()).thenReturn(-1L);
            when(rules.forItem(5002360)).thenReturn(PetPickupRules.ORDINARY);
            install(Character.class, owner, "petPickupBusy", new AtomicBoolean());
            doCallRealMethod().when(owner).pickupPetItem(drop, (byte) 0, 71);
            var acquisitions = new AtomicInteger();
            doAnswer(call -> {
                if (acquisitions.incrementAndGet() == 2) {
                    switch (change) {
                        case "rule" -> when(rules.forItem(5002360)).thenReturn(new Rule(false, 2, 0, 50));
                        case "filter" -> when(owner.isEquippedPetItemIgnore((byte) 0)).thenReturn(true);
                        case "equipment" -> when(owner.isEquippedItemPouch((byte) 0)).thenReturn(false);
                        case "expiry" -> when(item.getExpiration()).thenReturn(1L);
                        case "range" -> when(pet.getPos()).thenReturn(new Point(-200, 0));
                        case "uid" -> when(pet.getUniqueId()).thenReturn(83);
                        case "map" -> when(map.isCurrentPetDrop(drop)).thenReturn(false);
                        case "owner" -> when(drop.canBePickedBy(owner)).thenReturn(false);
                    }
                }
                return null;
            }).when(drop).lockItem();
            try (var active = mockStatic(PetPickupRules.class); var packets = mockStatic(PacketCreator.class)) {
                active.when(PetPickupRules::current).thenReturn(rules);
                new PetLootHandler().handlePacket(packet, client);
                assertEquals(2, acquisitions.get(), change);
                verify(drop, times(2)).unlockItem();
                verify(owner).enableActions();
                packets.verify(() -> PacketCreator.removeItemFromMap(anyInt(), anyInt(), anyInt(), anyBoolean(), anyInt()), never());
            }
        }
    }

    @Test
    void nearbyParallelPlatformsAreDistinctButAContinuousSlopeIsReachable() {
        var tree = new FootholdTree(new Point(-500, -500), new Point(500, 500));
        tree.insert(new Foothold(new Point(-100, 0), new Point(0, 0), 1));
        tree.insert(new Foothold(new Point(0, 0), new Point(100, 20), 2));
        tree.insert(new Foothold(new Point(-100, 35), new Point(100, 35), 3));
        assertTrue(PetPickupRange.sameFloor(tree, new Point(-40, -1), new Point(80, 16), 50));
        assertTrue(PetPickupRange.sameFloor(tree, new Point(80, 15), new Point(-40, 0), 50));
        assertFalse(PetPickupRange.sameFloor(tree, new Point(-40, -1), new Point(80, 35), 50));
        assertFalse(PetPickupRange.sameFloor(tree, new Point(80, 34), new Point(-40, 0), 50));
    }

    @Test
    void expiredOrReplacedObjectsCannotBePickedDuringTheCleanupInterval() throws Exception {
        var map = mock(MapleMap.class);
        var drop = mock(MapItem.class);
        var replacement = mock(MapItem.class);
        when(drop.getObjectId()).thenReturn(15);
        when(replacement.getObjectId()).thenReturn(15);
        doCallRealMethod().when(map).isCurrentPetDrop(any());
        install(MapleMap.class, map, "objectRLock", new ReentrantLock());
        install(MapleMap.class, map, "mapobjects", Map.of(15, drop));
        install(MapleMap.class, map, "droppedItems", Map.of(drop, 3000L, replacement, 3000L));
        try (var context = mockStatic(ServerManager.class)) {
            var app = mock(ApplicationContext.class);
            context.when(ServerManager::getApplicationContext).thenReturn(app);
            try (var service = mockStatic(Server.class)) {
                var server = mock(Server.class);
                service.when(Server::getInstance).thenReturn(server);
                when(server.getCurrentTime()).thenReturn(2999L);
                assertTrue(map.isCurrentPetDrop(drop));
                assertFalse(map.isCurrentPetDrop(replacement));
                when(server.getCurrentTime()).thenReturn(3000L);
                assertFalse(map.isCurrentPetDrop(drop));
            }
        }
    }

    @Test
    void simultaneousPetsShareOneAttemptAndTheNextPetCanRetry() throws Exception {
        var owner = mock(Character.class);
        var first = mock(MapItem.class);
        var second = mock(MapItem.class);
        var busy = new AtomicBoolean();
        install(Character.class, owner, "petPickupBusy", busy);
        doCallRealMethod().when(owner).pickupPetItem(any(), anyByte(), anyInt());
        var entered = new CountDownLatch(1);
        var released = new CountDownLatch(1);
        when(first.getDropTime()).thenAnswer(call -> {
            entered.countDown();
            released.await(5, TimeUnit.SECONDS);
            return System.currentTimeMillis();
        });
        when(second.getDropTime()).thenReturn(Long.MAX_VALUE);
        var firstTask = Thread.startVirtualThread(() -> owner.pickupPetItem(first, (byte) 0, 71));
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            owner.pickupPetItem(second, (byte) 1, 82);
            verify(second, never()).getDropTime();
        } finally {
            released.countDown();
            firstTask.join();
        }
        assertFalse(busy.get());
        owner.pickupPetItem(second, (byte) 1, 82);
        verify(second).getDropTime();
    }

    private static void install(Class<?> type, Object object, String name, Object value) throws Exception {
        var field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.set(object, value);
    }

    @Test
    void ladderMovementClearsTheOldGroundAndLandingRestoresIt() {
        var pet = mock(Pet.class);
        doCallRealMethod().when(pet).updatePosition(anyList());
        for (int stance : new int[]{30, 31, 6, 2}) {
            var step = new AbsoluteLifeMovement(0, new Point(10, 20), 100, stance);
            step.setFh(12);
            pet.updatePosition(List.of(step));
            verify(pet).setStance(stance);
        }
        verify(pet, times(2)).setFh(0);
        verify(pet, times(2)).setFh(12);
    }
}
