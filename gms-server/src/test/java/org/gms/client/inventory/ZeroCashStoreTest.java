package org.gms.client.inventory;

import org.gms.config.GameConfig;
import org.gms.dao.entity.ItemStoreRow;
import org.gms.dao.mapper.MtsPurchaseMapper.Wallet;
import org.gms.server.CashShop;
import org.gms.service.ItemStoreService;
import org.gms.service.MtsPurchaseService;
import org.gms.support.OfflineSkillContext;
import org.gms.util.DatabaseConnection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.Arrays;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class ZeroCashStoreTest {
    @Test void accountStoreDoesNotReuseEitherMarketNumber() {
        var ids = new HashSet<>(Arrays.asList(15, 16));
        for (var store : ItemFactory.values()) assertTrue(ids.add(store.getValue()), store.name());
        assertEquals(17, ItemFactory.CASH_ZERO.getValue());
        assertTrue(ItemFactory.CASH_ZERO.isAccountStore());
    }

    @Test void zeroUsesItsOwnStoreWhenSeparateAndTheSharedStoreWhenJoined() throws Exception {
        verifyRoundTrip(false, 10, ItemFactory.CASH_ZERO);
        verifyRoundTrip(true, 10, ItemFactory.CASH_OVERALL);
        verifyRoundTrip(false, 0, ItemFactory.CASH_EXPLORER);
        verifyRoundTrip(false, 1, ItemFactory.CASH_CYGNUS);
        verifyRoundTrip(false, 2, ItemFactory.CASH_ARAN);
    }

    private static void verifyRoundTrip(boolean joined, int jobType, ItemFactory expected) throws Exception {
        int account = 1001;
        int character = 8003;
        var wallet = mock(Wallet.class);
        var con = mock(Connection.class);
        try (var db = mockStatic(DatabaseConnection.class);
             var store = mockStatic(ItemStoreService.class);
             var balance = mockStatic(MtsPurchaseService.class);
             var config = mockStatic(GameConfig.class)) {
            db.when(DatabaseConnection::getConnection).thenReturn(con);
            balance.when(() -> MtsPurchaseService.loadWallet(account)).thenReturn(wallet);
            config.when(() -> GameConfig.getServerBoolean("use_joint_cash_shop_inventory")).thenReturn(joined);
            var shop = new CashShop(account, character, jobType);
            var equip = new Equip(1002001, (short) 1);
            ItemFactory.INVENTORY.receive(equip, character);
            var owned = new ItemStoreRow();
            equip.writeEquipmentKey(owned);
            assertTrue(shop.addToInventory(equip));
            var stored = new ItemStoreRow();
            equip.writeEquipmentKey(stored);
            assertEquals(expected.getValue(), stored.getStoreType());
            assertEquals(account, stored.getStoreOwner());
            assertEquals(owned.getInstanceId(), stored.getInstanceId());
            assertTrue(stored.getTransferFrom().test(owned.getClaimKey()));

            shop.removeFromInventory(equip);
            ItemFactory.INVENTORY.receive(equip, character);
            var returned = new ItemStoreRow();
            equip.writeEquipmentKey(returned);
            assertEquals(ItemFactory.INVENTORY.getValue(), returned.getStoreType());
            assertEquals(character, returned.getStoreOwner());
            assertEquals(stored.getInstanceId(), returned.getInstanceId());
            assertTrue(returned.getTransferFrom().test(stored.getClaimKey()));
            assertEquals(0, shop.getInventorySize());
        }
    }

    @Test void allFourInstanceLookupsUseTheAccountOwnerForZero() throws IOException {
        try (var input = ZeroCashStoreTest.class.getResourceAsStream("/org/gms/dao/mapper/ItemStoreMapper.xml")) {
            assertNotNull(input);
            var sql = new String(input.readAllBytes(), StandardCharsets.UTF_8).replaceAll("\\s+", "");
            String branch = "CASEWHENi.typeIN(2,3,4,5,7,17)THENi.accountidELSEi.characteridEND";
            assertEquals(4, (sql.length() - sql.replace(branch, "").length()) / branch.length());
        }
    }
}
