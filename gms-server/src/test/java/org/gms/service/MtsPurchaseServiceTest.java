package org.gms.service;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Item;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.MtsPurchaseMapper;
import org.gms.dao.mapper.MtsPurchaseMapper.Offer;
import org.gms.dao.mapper.MtsPurchaseMapper.Wallet;
import org.gms.net.server.coordinator.session.SessionCoordinator;
import org.gms.server.CashShop;
import org.gms.server.MTSItemInfo;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class MtsPurchaseServiceTest {
    private static final Offer OFFER = new Offer(77, 202, 2000000, 2, 1001);

    @Test
    void quotesAreBoundToMtsWindowSourceAndOriginalSeller() {
        var shop = mock(CashShop.class, CALLS_REAL_METHODS);
        var item = new Item(2000000, (short) 0, (short) 2);
        var rows = List.of(new MTSItemInfo(item, 1001, 77, 202, "seller", "2099-12-31"));
        shop.open(true);
        shop.rememberOffers(rows, false);
        assertNull(shop.offer(77, false));
        shop.openMts();
        shop.rememberOffers(rows, false);
        assertEquals(OFFER, shop.offer(77, false));
        assertNull(shop.offer(77, true));
        shop.rememberOffers(List.of(), false);
        assertNull(shop.offer(77, false));
        shop.rememberOffers(rows, true);
        assertEquals(OFFER, shop.offer(77, true));
        shop.open(false);
        shop.openMts();
        assertNull(shop.offer(77, true));
        assertEquals(1201, MtsPurchaseService.cost(1001));
        assertEquals(221, MtsPurchaseService.cost(110));
        assertEquals(-1, MtsPurchaseService.cost(109));
        assertEquals(-1, MtsPurchaseService.cost(Integer.MAX_VALUE));
        shop.gainCash(CashShop.NX_PREPAID, 90);
        assertFalse(shop.publishMts(91, 1091, 1));
        assertTrue(shop.publishMts(90, 1091, 1));
        assertFalse(shop.publishMts(90, 1091, 1));
        assertEquals(1091, shop.getCash(CashShop.NX_PREPAID));
        assertEquals(1L, shop.mtsWalletVersion());
    }

    private static final class Participant {
        final Character player = mock(Character.class);
        final Client client = mock(Client.class);
        final CashShop shop = mock(CashShop.class);

        Participant(int account, int cid, int balance, SessionCoordinator sessions) {
            when(sessions.onlineClient(account)).thenReturn(client);
            when(client.getPlayer()).thenReturn(player);
            when(client.getAccID()).thenReturn(account);
            when(client.isLoggedIn()).thenReturn(true);
            when(client.isSessionActive()).thenReturn(true);
            when(player.getClient()).thenReturn(client);
            when(player.getId()).thenReturn(cid);
            when(player.getAccountId()).thenReturn(account);
            when(player.getCashShop()).thenReturn(shop);
            when(player.readyForSlotPurchase()).thenAnswer(call -> Thread.holdsLock(player) && Thread.holdsLock(shop));
            when(shop.getCash(CashShop.NX_PREPAID)).thenReturn(balance);
            when(shop.publishMts(eq(balance), anyInt(), eq(1L))).thenReturn(true);
        }
    }

    private static final class Fixture {
        final SessionCoordinator sessions = mock(SessionCoordinator.class);
        final Participant buyer = new Participant(11, 101, 5000, sessions);
        // 账号在线，当前角色不是原挂单角色。
        final Participant seller = new Participant(22, 203, 90, sessions);
        final MtsPurchaseMapper mapper = mock(MtsPurchaseMapper.class);
        final Connection db = mock(Connection.class);

        Fixture() throws SQLException {
            when(buyer.shop.offer(77, true)).thenReturn(OFFER);
            when(buyer.shop.offer(77, false)).thenReturn(OFFER);
            when(db.getAutoCommit()).thenReturn(true);
            when(mapper.owner(202)).thenReturn(22);
            when(mapper.lockOwner(101)).thenReturn(11);
            when(mapper.lockOwner(202)).thenReturn(22);
            when(mapper.lockOwner(203)).thenReturn(22);
            when(mapper.lock(11)).thenReturn(new Wallet(11, 2, 5000, 0, 0, 0));
            when(mapper.lock(22)).thenReturn(new Wallet(22, 2, 90, 0, 0, 0));
            when(mapper.transfer(eq(OFFER), eq(101), anyString(), anyLong())).thenReturn(1);
            when(mapper.adjust(any(), anyInt())).thenReturn(1);
            when(mapper.record(any())).thenReturn(1);
            when(mapper.lockCart(77, 101)).thenReturn(9);
        }

        boolean purchase(boolean cart) {
            try (var borrowed = mockStatic(BorrowedMapper.class)) {
                borrowed.when(() -> BorrowedMapper.call(same(db), eq(MtsPurchaseMapper.class), any()))
                        .thenAnswer(call -> {
                            Function<MtsPurchaseMapper, ?> operation = call.getArgument(2);
                            return operation.apply(mapper);
                        });
                return MtsPurchaseService.purchase(buyer.client, 77, cart, sessions, () -> db);
            }
        }
    }

    @Test
    void bothEntryPointsPublishOnceAfterCommitAndUseTheActualOnlineCharacter() throws Exception {
        for (boolean cart : List.of(false, true)) {
            var f = new Fixture();
            assertTrue(f.purchase(cart));
            var order = inOrder(f.mapper, f.db, f.buyer.shop, f.seller.shop);
            order.verify(f.mapper).lock(11);
            order.verify(f.mapper).lock(22);
            order.verify(f.mapper).lockOwner(203);
            order.verify(f.mapper).transfer(eq(OFFER), eq(101), anyString(), anyLong());
            if (cart) order.verify(f.mapper).lockCart(77, 101);
            else verify(f.mapper, never()).lockCart(anyInt(), anyInt());
            order.verify(f.mapper).adjust(any(), eq(3799));
            order.verify(f.mapper).adjust(any(), eq(1091));
            order.verify(f.mapper).record(any());
            order.verify(f.db).commit();
            order.verify(f.buyer.shop).publishMts(5000, 3799, 1);
            order.verify(f.seller.shop).publishMts(90, 1091, 1);
            verify(f.db, never()).rollback();
        }
    }

    @Test
    void refusalAndSessionReplacementNeverPublishOrCharge() throws Exception {
        var self = new Fixture();
        when(self.mapper.owner(202)).thenReturn(11);
        assertFalse(self.purchase(false));
        verify(self.mapper, never()).lock(anyInt());
        var stale = new Fixture();
        when(stale.seller.shop.mtsWalletVersion()).thenReturn(1L);
        assertFalse(stale.purchase(false));
        verify(stale.mapper, never()).adjust(any(), anyInt());
        var changed = new Fixture();
        when(changed.mapper.record(any())).thenAnswer(call -> {
            when(changed.sessions.onlineClient(11)).thenReturn(null);
            return 1;
        });
        assertFalse(changed.purchase(true));
        verify(changed.db).rollback();
        verify(changed.db, never()).commit();
        verify(changed.buyer.shop, never()).publishMts(anyInt(), anyInt(), anyLong());
        verify(changed.seller.shop, never()).publishMts(anyInt(), anyInt(), anyLong());
    }

    @Test
    void unknownCommitAndPostCommitProjectionFailureFreezeBothSides() throws Exception {
        for (boolean loseAcknowledgement : List.of(true, false)) {
            var f = new Fixture();
            if (loseAcknowledgement) {
                doThrow(new SQLException("lost")).when(f.db).commit();
                when(f.mapper.confirmed(eq(77), anyString())).thenReturn(null);
            } else {
                when(f.seller.shop.publishMts(90, 1091, 1)).thenReturn(false);
            }
            assertFalse(f.purchase(false));
            verify(f.db).commit();
            if (loseAcknowledgement) {
                verify(f.mapper).confirmed(eq(77), anyString());
                verify(f.buyer.shop, never()).publishMts(anyInt(), anyInt(), anyLong());
                verify(f.seller.shop, never()).publishMts(anyInt(), anyInt(), anyLong());
            }
            verify(f.buyer.player).requireInventoryReload();
            verify(f.seller.player).requireInventoryReload();
            verify(f.buyer.client).closeSession();
            verify(f.seller.client).closeSession();
        }
    }
}
