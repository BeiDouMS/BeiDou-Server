package org.gms.server;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.TradeOffer;
import org.gms.client.inventory.manipulator.KarmaManipulator;
import org.gms.config.GameConfig;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.net.server.channel.handlers.PlayerInteractionHandler;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@org.junit.jupiter.api.extension.ExtendWith(org.gms.support.OfflineGameContext.class)
class TradeBindingTest {
    private static void sendOffer(Item item, boolean restricted, boolean allowNoDrop, boolean cashBlocked, boolean accepted) {
        sendOffer(item, restricted, allowNoDrop, cashBlocked, accepted, 1);
    }

    private static void sendOffer(Item item, boolean restricted, boolean allowNoDrop, boolean cashBlocked,
                                  boolean accepted, int target) {
        try (var packets = mockStatic(PacketCreator.class);
             var settings = mockStatic(GameConfig.class);
             var data = mockStatic(ItemInformationProvider.class)) {
            ItemInformationProvider provider = mock(ItemInformationProvider.class);
            data.when(ItemInformationProvider::getInstance).thenReturn(provider);
            when(provider.isDropRestricted(item.getItemId())).thenReturn(restricted);
            when(provider.isUnmerchable(item.getItemId())).thenReturn(cashBlocked);
            settings.when(() -> GameConfig.getServerBoolean("trade_limit_item_nodrop")).thenReturn(allowNoDrop);
            Client client = mock(Client.class);
            Character chr = mock(Character.class);
            Character peer = mock(Character.class);
            Trade trade = new Trade((byte) 0, chr);
            Trade partner = new Trade((byte) 1, peer);
            trade.setPartner(partner);
            partner.setPartner(trade);
            trade.setFullTrade(true);
            partner.setFullTrade(true);
            when(chr.getTrade()).thenReturn(trade);
            when(peer.getTrade()).thenReturn(partner);
            when(client.tryacquireClient()).thenReturn(true);
            when(client.getPlayer()).thenReturn(chr);
            InventoryType type = item.getInventoryType();
            Inventory bag = new Inventory(chr, type, (short) 1);
            bag.addItem(item);
            when(chr.getInventory(type)).thenReturn(bag);
            ByteBuf body = Unpooled.buffer().writeByte(0x0F).writeByte(type.getType())
                    .writeShortLE(1).writeShortLE(1).writeByte(target);
            try {
                new PlayerInteractionHandler().handlePacket(new ByteBufInPacket(body), client);
            } finally {
                body.release();
            }
            verify(client).releaseClient();
            assertSame(item, bag.getItem((short) 1));
            assertEquals(1, item.getQuantity());
            assertEquals(accepted ? 1 : 0, trade.getItems().size());
            if (!accepted) packets.verify(PacketCreator::enableActions);
            else assertEquals(target, trade.getItems().getFirst().getPosition());
        }
    }

    @Test
    void secondPageUsesAbsoluteSlotNumbersOnBothEnds() {
        for (int target : new int[]{0, 1, 9, 10, 18, 19, 255}) {
            Item item = new Item(2000000, (short) 1, (short) 1);
            sendOffer(item, false, false, false, target >= 1 && target <= 18, target);
        }
        try (var data = mockStatic(ItemInformationProvider.class)) {
            data.when(ItemInformationProvider::getInstance).thenReturn(mock(ItemInformationProvider.class));
            Item item = new Item(2000000, (short) 18, (short) 1);
            for (byte side : new byte[]{0, 1}) {
                byte[] bytes = PacketCreator.getTradeItemAdd(side, item).getBytes();
                assertEquals(0x0F, bytes[2]);
                assertEquals(side, bytes[3]);
                assertEquals(18, bytes[4]);
            }
        }
    }

    @Test
    void explicitBindingSurvivesTemplateOverrideAndCannotBeQuoted() {
        Item item = new Item(2000000, (short) 1, (short) 1);
        try (var data = mockStatic(ItemInformationProvider.class)) {
            data.when(ItemInformationProvider::getInstance).thenReturn(mock(ItemInformationProvider.class));
            item.setFlag(ItemConstants.UNTRADEABLE);
        }
        sendOffer(item, false, true, false, false);
        Inventory bag = new Inventory(mock(Character.class), InventoryType.USE, (short) 1);
        bag.addItem(item);
        assertNull(TradeOffer.create(bag, item, (short) 1, (byte) 1));
    }

    @Test
    void onlyOneKarmaTransferAndNoRelaxationOfTemplatePolicy() {
        Item item = new Item(2000000, (short) 1, (short) 1);
        sendOffer(item, true, false, false, false);
        sendOffer(item, true, true, false, true);
        try (var data = mockStatic(ItemInformationProvider.class)) {
            data.when(ItemInformationProvider::getInstance).thenReturn(mock(ItemInformationProvider.class));
            KarmaManipulator.setKarmaFlag(item);
        }
        sendOffer(item, true, false, false, true);
        try (var data = mockStatic(ItemInformationProvider.class)) {
            data.when(ItemInformationProvider::getInstance).thenReturn(mock(ItemInformationProvider.class));
            KarmaManipulator.toggleKarmaFlagToUntradeable(item);
        }
        assertTrue(item.isUntradeable());
        sendOffer(item, true, true, false, false);
    }

    @Test
    void blockedCashOfferLeavesOriginalInCashBag() {
        sendOffer(new Item(5072000, (short) 1, (short) 1), false, true, true, false);
    }
}
