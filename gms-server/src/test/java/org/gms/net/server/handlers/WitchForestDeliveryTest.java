package org.gms.net.server.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.dao.entity.WitchRewardDO;
import org.gms.net.packet.InPacket;
import org.gms.server.CashShop;
import org.gms.server.witch.WitchConfigManager;
import org.gms.support.OfflineSkillContext;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class WitchForestDeliveryTest {
    @Test void staleQuoteCannotSpendAndOnlyDeliveredRewardsAreCharged() {
        try (var config = mockStatic(WitchConfigManager.class);
             var items = mockStatic(InventoryManipulator.class);
             var packets = mockStatic(PacketCreator.class)) {
            Client c = mock(Client.class);
            Character chr = mock(Character.class);
            CashShop cash = mock(CashShop.class);
            Inventory inventory = mock(Inventory.class);
            AtomicInteger balance = new AtomicInteger(100);
            when(c.getPlayer()).thenReturn(chr);
            when(chr.getId()).thenReturn(887712);
            when(chr.getCashShop()).thenReturn(cash);
            when(chr.isAlive()).thenReturn(true);
            when(chr.isLoggedInWorld()).thenReturn(true);
            when(chr.getInventory(InventoryType.USE)).thenReturn(inventory);
            when(cash.getCash(CashShop.NX_CREDIT)).thenAnswer(a -> balance.get());
            doAnswer(a -> {balance.addAndGet(a.getArgument(1)); return null;})
                    .when(cash).gainCash(eq(CashShop.NX_CREDIT), anyInt());
            var reward = new WitchRewardDO();
            reward.setItemId(2000000);
            reward.setQty(1);
            reward.setGrade(0);
            config.when(() -> WitchConfigManager.cost(false)).thenReturn(20);
            config.when(WitchConfigManager::tenDrawCount).thenReturn(3);
            config.when(() -> WitchConfigManager.draw(false)).thenReturn(reward);
            var handler = new WitchForestHandler();
            handler.handlePacket(request(10), c);
            assertEquals(100, balance.get());
            items.verifyNoInteractions();
            items.when(() -> InventoryManipulator.addDefaultGrant(c, 2000000, (short) 1)).thenReturn(true, false);
            handler.handlePacket(request(20), c);
            assertEquals(80, balance.get());
            verify(inventory, times(2)).unlockInventory();
            items.verify(() -> InventoryManipulator.addDefaultGrant(c, 2000000, (short) 1), times(2));
            handler.handlePacket(request(20), c);
            assertEquals(80, balance.get());
        }
    }

    @Test void fullBagDoesNotConvertTimedSignedOrBoundStacksToPermanent() {
        Client client = mock(Client.class);
        Character player = mock(Character.class);
        Inventory bag = mock(Inventory.class);
        var stack = mock(org.gms.client.inventory.Item.class);
        var provider = mock(org.gms.server.ItemInformationProvider.class);
        when(client.getPlayer()).thenReturn(player);
        when(player.getInventory(InventoryType.USE)).thenReturn(bag);
        when(bag.listById(2000000)).thenReturn(java.util.List.of(stack));
        when(bag.isFull(0)).thenReturn(true);
        when(provider.getSlotMax(client, 2000000)).thenReturn((short) 100);
        try (var providers = mockStatic(org.gms.server.ItemInformationProvider.class)) {
            providers.when(org.gms.server.ItemInformationProvider::getInstance).thenReturn(provider);
            when(stack.getExpiration()).thenReturn(123456789L);
            assertFalse(InventoryManipulator.addDefaultGrant(client, 2000000, (short) 1));
            when(stack.getExpiration()).thenReturn(-1L);
            when(stack.getOwner()).thenReturn("someone");
            assertFalse(InventoryManipulator.addDefaultGrant(client, 2000000, (short) 1));
            when(stack.getOwner()).thenReturn("");
            when(stack.getFlag()).thenReturn((short) 1);
            assertFalse(InventoryManipulator.addDefaultGrant(client, 2000000, (short) 1));
            verify(stack, never()).setQuantity(anyShort());
            verify(stack, never()).setExpiration(anyLong());
            verify(bag, times(3)).unlockInventory();
        }
    }

    private static InPacket request(int price) {
        var request = mock(InPacket.class);
        when(request.available()).thenReturn(10, 9, 8);
        when(request.readByte()).thenReturn((byte) 1);
        when(request.readInt()).thenReturn(price, 3);
        return request;
    }

    @Test void multiplicationAndResultCountFitWireFormat() {
        assertFalse(WitchForestHandler.validPrice(Integer.MAX_VALUE, 2));
        assertFalse(WitchForestHandler.validPrice(1, 256));
        assertFalse(WitchForestHandler.validPrice(-1, 1));
        assertTrue(WitchForestHandler.validPrice(10, 10));
    }
}
