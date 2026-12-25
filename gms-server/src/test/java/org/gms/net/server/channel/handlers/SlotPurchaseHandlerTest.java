package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.config.I18nConfig;
import org.gms.constants.id.ItemId;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.SlotPurchaseMapper;
import org.gms.manager.ServerManager;
import org.gms.net.server.coordinator.session.SessionCoordinator;
import org.gms.property.ServiceProperty;
import org.gms.server.CashShop;
import org.gms.server.cashshop.CashShopCatalog;
import org.gms.server.cashshop.CashShopWindowPurchase;
import org.gms.service.SlotPurchaseService;
import org.gms.util.DatabaseConnection;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.context.MessageSource;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.Mockito.*;

class SlotPurchaseHandlerTest {
    @BeforeAll
    static void initializeOfflineClasses() throws ClassNotFoundException {
        var context = mock(ApplicationContext.class);
        var settings = new ServiceProperty();
        settings.setLanguage("zh-CN");
        var messages = new I18nConfig();
        when(context.getBean(ServiceProperty.class)).thenReturn(settings);
        when(context.getBean("messageSource", MessageSource.class)).thenReturn(messages.messageSource());
        when(context.getBean("logSource", MessageSource.class)).thenReturn(messages.logSource());
        when(context.getBean("exceptionSource", MessageSource.class)).thenReturn(messages.exceptionSource());
        try (var manager = mockStatic(ServerManager.class)) {
            manager.when(ServerManager::getApplicationContext).thenReturn(context);
            Class.forName(Character.class.getName());
            Class.forName(CashShop.class.getName());
            Class.forName(InventoryType.class.getName());
        }
    }

    @Test
    void rejectsWrongCategoryAndNearbyIdsOnTheLegacyProtocol() {
        assertEquals(0, CashOperationHandler.slotProduct(8, 5430000));
        assertEquals(-1, CashOperationHandler.slotProduct(8, 5431000));
        assertEquals(-1, CashOperationHandler.slotProduct(8, 2000000));
        assertEquals(-1, CashOperationHandler.slotProduct(8, 9110000));
        assertEquals(5, CashOperationHandler.slotProduct(7, 9110000));
        assertEquals(-1, CashOperationHandler.slotProduct(7, 9111000));
        for (int type = 1; type <= 4; type++) {
            assertEquals(type, CashOperationHandler.slotProduct(6, 9110000 + type * 1000));
            assertEquals(-1, CashOperationHandler.slotProduct(6, 9110001 + type * 1000));
        }
        assertEquals(-1, CashOperationHandler.slotProduct(6, 9110000));
    }

    @Test
    void veteranCardRejectsOutOfRangeBonusIndicesBeforeBuildingACharacter() {
        for (int job : new int[]{0, 1}) {
            assertFalse(UseCashItemHandler.validCardJob(job, -1));
            assertTrue(UseCashItemHandler.validCardJob(job, 0));
            assertTrue(UseCashItemHandler.validCardJob(job, 10));
            assertFalse(UseCashItemHandler.validCardJob(job, 11));
        }
        assertFalse(UseCashItemHandler.validCardJob(-1, 0));
        assertFalse(UseCashItemHandler.validCardJob(5, 0));
        assertTrue(UseCashItemHandler.validCardJob(4, 0));
    }

    @Test
    void duplicateClickIsBlockedOnTheSameClient() {
        Client client = mock(Client.class, CALLS_REAL_METHODS);
        var registry = mock(SessionCoordinator.class);
        try (var sessions = mockStatic(SessionCoordinator.class)) {
            sessions.when(SessionCoordinator::getInstance).thenReturn(registry);
            assertFalse(client.slotPurchaseReady());
            when(registry.ownsOnlineClient(client)).thenReturn(true);
            assertTrue(client.slotPurchaseReady());
            client.recordSlotPurchase();
            assertFalse(client.slotPurchaseReady());
        }
    }

    @Test
    void windowCartCombinesAllSlotLinesAndRejectsMixedDeliveriesBeforePayment() {
        var client = mock(Client.class);
        var player = mock(Character.class);
        var shop = mock(CashShop.class);
        when(client.tryacquireClient()).thenReturn(true);
        when(player.getCashShop()).thenReturn(shop);
        when(player.canGainSlots(anyInt(), anyInt())).thenReturn(true);
        when(shop.getCash(CashShop.NX_CREDIT)).thenReturn(20000);
        try (var catalog = mockStatic(CashShopCatalog.class);
             var service = mockStatic(SlotPurchaseService.class)) {
            for (int id : new int[]{9110004, 9110000, 9113000}) {
                var row = new CashShopCatalog.Row(id, id == 9110004 ? 4000 : 6400, 1, 0, 0, 0, 0, "");
                catalog.when(() -> CashShopCatalog.byItemId(id)).thenReturn(row);
            }
            var mixed = CashShopWindowPurchase.buy(client, player, new int[]{9110004, 2000000});
            assertFalse(mixed.ok());
            assertEquals(0, mixed.delivered());
            assertEquals(0, mixed.spent());
            service.verifyNoInteractions();
            var refused = CashShopWindowPurchase.buy(client, player, new int[]{9110004, 9110000, 9113000});
            assertFalse(refused.ok());
            service.verify(() -> SlotPurchaseService.purchase(same(client), same(player), eq(CashShop.NX_CREDIT),
                    eq(16800), aryEq(new int[]{0, 12, 0, 0, 8})));
            verify(client, times(2)).releaseClient();
            verify(shop, never()).gainCash(anyInt(), anyInt());
        }
    }

    private static final class Purchase {
        final Client client = mock(Client.class);
        final Character player = mock(Character.class);
        final CashShop shop = mock(CashShop.class);
        final Connection connection = mock(Connection.class);
        final SlotPurchaseMapper mapper = mock(SlotPurchaseMapper.class);

        Purchase() throws SQLException {
            when(client.getPlayer()).thenReturn(player);
            when(client.isLoggedIn()).thenReturn(true);
            when(client.isSessionActive()).thenReturn(true);
            when(client.slotPurchaseReady()).thenReturn(true);
            when(client.getAccID()).thenReturn(11);
            when(client.getCharacterSlots()).thenReturn((short) 3);
            when(player.getAccountId()).thenReturn(11);
            when(player.getId()).thenReturn(101);
            when(player.getClient()).thenReturn(client);
            when(player.getCashShop()).thenReturn(shop);
            when(player.readyForSlotPurchase()).thenAnswer(call -> Thread.holdsLock(player));
            when(shop.getCash(1)).thenReturn(8000);
            when(connection.getAutoCommit()).thenReturn(true, false);
            when(mapper.lockAccount(any())).thenReturn(11);
            when(mapper.lockCharacter(any())).thenReturn(101);
            when(mapper.charge(any(), any())).thenReturn(1);
            when(mapper.increaseCharacterSlots(any(), anyInt())).thenReturn(1);
        }

        boolean buy() {
            try (var db = mockStatic(DatabaseConnection.class); var bridge = mockStatic(BorrowedMapper.class)) {
                db.when(DatabaseConnection::getConnection).thenReturn(connection);
                bridge.when(() -> BorrowedMapper.call(same(connection), eq(SlotPurchaseMapper.class), any()))
                        .thenAnswer(call -> {
                            Function<SlotPurchaseMapper, ?> operation = call.getArgument(2);
                            return operation.apply(mapper);
                        });
                return SlotPurchaseService.purchase(client, player, 1, 6900, SlotPurchaseService.ACCOUNT, 1);
            }
        }
    }

    @Test
    void inMemoryDebitAndSlotIncreaseFollowTheCommit() throws Exception {
        var purchase = new Purchase();
        assertTrue(purchase.buy());
        var order = inOrder(purchase.connection, purchase.client, purchase.shop);
        order.verify(purchase.connection).commit();
        order.verify(purchase.client).setCharacterSlots((byte) 4);
        order.verify(purchase.shop).gainCash(1, -6900);
        order.verify(purchase.client).recordSlotPurchase();
        verify(purchase.player, never()).requireSlotPurchaseReload();
    }

    @Test
    void disconnectBeforeCommitRollsBackWithoutChangingMemory() throws Exception {
        var purchase = new Purchase();
        when(purchase.client.isSessionActive()).thenReturn(true, false);
        assertFalse(purchase.buy());
        verify(purchase.connection).rollback();
        verify(purchase.connection, never()).commit();
        verify(purchase.client, never()).setCharacterSlots(anyByte());
        verify(purchase.shop, never()).gainCash(anyInt(), anyInt());
    }

    @Test
    void lostReplyFreezesOldSaveAndClosesTheClientWithoutBlindRefund() throws Exception {
        var purchase = new Purchase();
        doThrow(new SQLException()).when(purchase.connection).commit();
        assertFalse(purchase.buy());
        verify(purchase.player).requireSlotPurchaseReload();
        verify(purchase.client).closeSession();
        verify(purchase.client, never()).setCharacterSlots(anyByte());
        verify(purchase.shop, never()).gainCash(anyInt(), anyInt());
    }

    @Test
    void invalidNameCannotSpendCardOrIncreaseSlotsAndOriginalSlotIsRequired() {
        Client client = mock(Client.class);
        Character player = mock(Character.class);
        Inventory inventory = mock(Inventory.class);
        when(client.getPlayer()).thenReturn(player);
        when(client.isLoggedIn()).thenReturn(true);
        when(client.isSessionActive()).thenReturn(true);
        when(client.slotPurchaseReady()).thenReturn(true);
        when(client.canGainCharacterSlot()).thenReturn(true);
        when(client.getCharacterSlots()).thenReturn((short) 3);
        when(client.getAccID()).thenReturn(11);
        when(player.getAccountId()).thenReturn(11);
        when(player.getClient()).thenReturn(client);
        when(player.isAlive()).thenReturn(true);
        when(player.readyForSlotPurchase()).thenReturn(true);
        when(player.getInventory(InventoryType.CASH)).thenReturn(inventory);
        when(inventory.getSlotLimit()).thenReturn((short) 24);
        var card = new Item(ItemId.MAPLE_LIFE_B, (short) 2, (short) 1);
        when(inventory.getItem((short) 2)).thenReturn(card);
        AtomicInteger creates = new AtomicInteger();
        assertEquals(-2, SlotPurchaseService.useCharacterCard(client, player, (short) 1, ItemId.MAPLE_LIFE_B,
                creates::incrementAndGet));
        assertEquals(0, creates.get());
        assertEquals(-1, SlotPurchaseService.useCharacterCard(client, player, (short) 2, ItemId.MAPLE_LIFE_B, () -> {
            assertTrue(SlotPurchaseService.hasProvisionalSlot(client));
            creates.incrementAndGet();
            return -1;
        }));
        assertFalse(SlotPurchaseService.hasProvisionalSlot(client));
        assertEquals(1, creates.get());
        assertEquals(1, card.getQuantity());
        verify(client, never()).setCharacterSlots(anyByte());
        verify(client, never()).recordSlotPurchase();
        verify(player, never()).requireSlotPurchaseReload();
        when(client.canGainCharacterSlot()).thenReturn(false);
        assertEquals(-3, SlotPurchaseService.useCharacterCard(client, player, (short) 2, ItemId.MAPLE_LIFE_B,
                creates::incrementAndGet));
        assertEquals(1, creates.get());
    }
}
