package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.config.GameConfig;
import org.gms.server.maps.MapleMap;
import org.gms.util.DatabaseConnection;
import org.gms.util.I18nUtil;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;

import java.awt.Point;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TradeGuardTest {
    private final MapleMap map = mock(MapleMap.class);

    private Character participant(int id, long balance) {
        Character chr = mock(Character.class);
        Client client = mock(Client.class);
        when(chr.getId()).thenReturn(id);
        when(chr.getMap()).thenReturn(map);
        when(chr.getPosition()).thenReturn(new Point());
        when(chr.isLoggedInWorld()).thenReturn(true);
        when(chr.getClient()).thenReturn(client);
        when(client.getPlayer()).thenReturn(chr);
        when(chr.ownsTradeSession(client)).thenReturn(true);
        for (InventoryType type : InventoryType.values()) {
            when(chr.getInventory(type)).thenReturn(new Inventory(chr, type, (short) 24));
        }
        when(chr.getMeso()).thenReturn(balance);
        when(chr.canHoldMeso(anyLong())).thenReturn(true);
        Trade trade = new Trade((byte) (id - 1), chr);
        trade.setFullTrade(true);
        AtomicReference<Trade> active = new AtomicReference<>(trade);
        when(chr.getTrade()).thenAnswer(call -> active.get());
        doAnswer(call -> { active.set(call.getArgument(0)); return null; }).when(chr).setTrade(nullable(Trade.class));
        return chr;
    }

    private void checkLateDeparture(Consumer<Character> invalidate) {
        try (var packets = mockStatic(PacketCreator.class);
             var settings = mockStatic(GameConfig.class);
             var provider = mockStatic(ItemInformationProvider.class);
             var db = mockStatic(DatabaseConnection.class)) {
            Character payer = participant(1, 1);
            Character receiver = participant(2, 0);
            payer.getTrade().setPartner(receiver.getTrade());
            receiver.getTrade().setPartner(payer.getTrade());
            payer.getTrade().setMeso(1);
            when(payer.settleTrade(eq(1L), eq(0L), any())).thenAnswer(call ->
                    call.<BooleanSupplier>getArgument(2).getAsBoolean());
            when(receiver.settleTrade(eq(0L), eq(1L), any())).thenAnswer(call -> {
                assertTrue(Thread.holdsLock(payer) && Thread.holdsLock(receiver));
                invalidate.accept(receiver);
                return call.<BooleanSupplier>getArgument(2).getAsBoolean();
            });
            Trade.completeTrade(payer);
            Trade.completeTrade(receiver);
            verify(receiver).settleTrade(eq(0L), eq(1L), any());
            assertNull(payer.getTrade());
            assertNull(receiver.getTrade());
            packets.verify(() -> PacketCreator.getTradeResult((byte) 0, (byte) 12));
            packets.verify(() -> PacketCreator.getTradeResult((byte) 1, (byte) 12));
            db.verifyNoInteractions();
        }
    }

    @Test
    void disconnectAfterBothConfirmCannotCommitPastTheLogoutSave() {
        checkLateDeparture(peer -> when(peer.isLoggedInWorld()).thenReturn(false));
    }

    @Test
    void sameMapIdInAnotherInstanceCannotReceiveTheTrade() {
        checkLateDeparture(peer -> {
            MapleMap otherInstance = mock(MapleMap.class);
            when(peer.getMap()).thenReturn(otherInstance);
        });
    }

    @Test
    void movingOutOfRangeOrChangingMapBeforeCommitCancelsBothSides() {
        checkLateDeparture(peer -> when(peer.getPosition()).thenReturn(new Point(640, 0)));
        checkLateDeparture(peer -> when(peer.isChangingMaps()).thenReturn(true));
    }

    private void checkWalletLimit(boolean receiverFirst) {
        try (var packets = mockStatic(PacketCreator.class);
             var texts = mockStatic(I18nUtil.class);
             var settings = mockStatic(GameConfig.class);
             var db = mockStatic(DatabaseConnection.class)) {
            texts.when(() -> I18nUtil.getMessage("Trade.message.Mesos.Player")).thenReturn("self");
            texts.when(() -> I18nUtil.getMessage("Trade.message.Mesos.Partner")).thenReturn("peer");
            Character payer = participant(1, 100000);
            Character receiver = participant(2, Long.MAX_VALUE);
            payer.getTrade().setPartner(receiver.getTrade());
            receiver.getTrade().setPartner(payer.getTrade());
            payer.getTrade().setMeso(100000);
            receiver.getTrade().setMeso(99199); // 税后收到 99200，净多一枚金币。
            Trade.completeTrade(receiverFirst ? receiver : payer);
            Trade.completeTrade(receiverFirst ? payer : receiver);
            assertNull(payer.getTrade());
            assertNull(receiver.getTrade());
            verify(payer).message("peer");
            verify(receiver).message("self");
            verify(payer, never()).settleTrade(anyLong(), anyLong(), any());
            verify(receiver, never()).settleTrade(anyLong(), anyLong(), any());
            db.verifyNoInteractions();
        }
    }

    @Test
    void depletedOfferCancelsWithoutBlamingTheReceiversCapacity() {
        try (var packets = mockStatic(PacketCreator.class);
             var db = mockStatic(DatabaseConnection.class)) {
            Character payer = participant(1, 1);
            Character receiver = participant(2, 0);
            payer.getTrade().setPartner(receiver.getTrade());
            receiver.getTrade().setPartner(payer.getTrade());
            payer.getTrade().setMeso(1);
            Trade.completeTrade(payer);
            when(payer.getMeso()).thenReturn(0L);
            Trade.completeTrade(receiver);
            assertNull(payer.getTrade());
            assertNull(receiver.getTrade());
            verify(payer, never()).message(anyString());
            verify(receiver, never()).message(anyString());
            verify(payer, never()).settleTrade(anyLong(), anyLong(), any());
            db.verifyNoInteractions();
        }
    }

    @Test
    void overLimitPlayerReceivesOwnMessageWhenConfirmingFirst() {
        checkWalletLimit(true);
    }

    @Test
    void overLimitPlayerReceivesOwnMessageWhenConfirmingLast() {
        checkWalletLimit(false);
    }
}
