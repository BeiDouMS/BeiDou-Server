package org.gms.server.artisan;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.combat.element.ElementCode;
import org.gms.combat.element.ElementalEnchantService;
import org.gms.combat.element.ElementalSnapshot;
import org.gms.dao.entity.CharacterElementStateDO;
import org.gms.dao.entity.EquipElementEnchantDO;
import org.gms.dao.mapper.CharacterElementStateMapper;
import org.gms.dao.mapper.EquipElementEnchantMapper;
import org.gms.dao.mapper.ItemStoreMapper;
import org.gms.server.ItemInformationProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.gms.support.OfflineSkillContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedStatic;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import static org.gms.server.artisan.ArtisanLedger.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class ArtisanElementsTest {
    private static final long UID = 9_007_199_254_740_993L; // 大于 JS 安全整数上限
    private static final short MAIN = -11;
    private static final int ROLE = 136, ACCOUNT = 15, ITEM = 1302000;
    private final Character owner = mock(Character.class);
    private final Inventory bag = mock(Inventory.class);
    private final Equip sword = mock(Equip.class);
    private final ArtisanStore store = mock(ArtisanStore.class);
    private final ArtisanPayouts payouts = mock(ArtisanPayouts.class);
    private final CharacterElementStateMapper states = mock(CharacterElementStateMapper.class);
    private final EquipElementEnchantMapper enchants = mock(EquipElementEnchantMapper.class);
    private final ItemStoreMapper items = mock(ItemStoreMapper.class);
    private final ElementalEnchantService service = mock(ElementalEnchantService.class);
    private final ArtisanElements workshop = new ArtisanElements(store, payouts, states, enchants, items, service);
    private final CharacterElementStateDO state = CharacterElementStateDO.builder().characterId(ROLE)
            .activeElement((byte) 2).unlockedMask((byte) 2).build();
    private final ItemInformationProvider provider = mock(ItemInformationProvider.class);
    private MockedStatic<ItemInformationProvider> providers;
    private ArtisanLedger ledger;

    @BeforeEach void setup() {
        providers = mockStatic(ItemInformationProvider.class);
        providers.when(ItemInformationProvider::getInstance).thenReturn(provider);
        var c = mock(Client.class);
        when(c.getPlayer()).thenReturn(owner);
        when(owner.getClient()).thenReturn(c);
        when(owner.getId()).thenReturn(ROLE);
        when(owner.getAccountId()).thenReturn(ACCOUNT);
        when(owner.isAlive()).thenReturn(true);
        when(owner.isLoggedInWorld()).thenReturn(true);
        when(owner.getArtisan()).thenReturn(new ArtisanProgress());
        when(owner.getInventory(InventoryType.EQUIPPED)).thenReturn(bag);
        when(bag.getItem(MAIN)).thenReturn(sword);
        doReturn(List.of(sword)).when(bag).list();
        when(sword.getEquipmentInstanceId()).thenReturn(UID);
        when(sword.getPosition()).thenReturn(MAIN);
        when(sword.getItemId()).thenReturn(ITEM);
        when(service.onPermanentUnlock(eq(owner), any())).thenReturn(true);
        when(service.refreshEquipped(owner)).thenReturn(true);
        when(service.getSnapshot(owner)).thenReturn(ElementalSnapshot.builder().equippedMask((byte) 1).build());
        when(states.selectOneByQuery(any())).thenReturn(state);
        when(items.lockOwnedInstance(ROLE, ITEM, UID)).thenReturn(UID);
        int[] values = new int[34];
        values[CREDIT] = 1000;
        values[SEAL] = 10;
        values[STAR] = 3;
        ledger = ArtisanLedger.read(Arrays.toString(values),null,Instant.now());
        when(store.load(eq(ACCOUNT),eq(ROLE),any())).thenAnswer(v -> ledger);
        when(store.change(eq(ACCOUNT),eq(ROLE),any(),any())).thenAnswer(v -> {
            v.<Consumer<ArtisanLedger>>getArgument(3).accept(ledger);
            return ledger;
        });
    }

    @AfterEach void done() { providers.close(); }

    @Test void permanentUnlockPreservesActiveAndDoesNotTreatBorrowedAsPaid() {
        var s = workshop.session(owner);
        assertTrue((s.view().status().getEquippedMask() & 1) != 0);
        assertEquals(2,s.view().permanent());
        assertNull(s.preview(2,-1));
        assertNull(s.preview(1,0));
        assertEquals(50,s.preview(1,-1).price().fee());
        when(states.upsertState(ROLE,(byte) 2,(byte) 3)).thenReturn(1);
        assertEquals("OK",s.confirm());
        assertEquals("CHANGED",s.confirm());
        assertEquals(950,ledger.get(CREDIT));
        assertEquals(280,ledger.get(ENERGY));
        verify(service,times(1)).onPermanentUnlock(owner, ElementCode.FIRE);
        verifyNoInteractions(items);
    }

    @Test void duplicateOrFailedUnlockNeverSpends() {
        var s = workshop.session(owner);
        s.preview(1,-1);
        state.setUnlockedMask((byte) 3);
        assertEquals("CHANGED",s.confirm());
        state.setUnlockedMask((byte) 2);
        s.preview(1,-1);
        assertEquals("FAILED",s.confirm());
        assertEquals(1000,ledger.get(CREDIT));
        verify(service,never()).onPermanentUnlock(any(),any());
    }

    @Test void firstEnchantUsesExactInstanceAndChargesOnlyOnce() {
        var s = workshop.session(owner);
        assertEquals(ITEM,s.view().pieces().get(0).item());
        assertEquals(1,s.preview(2,0).after().tier());
        when(enchants.insertSelective(any())).thenReturn(1);
        assertEquals("OK",s.confirm());
        assertEquals("CHANGED",s.confirm());
        verify(enchants).insertSelective(argThat(row -> row.getInventoryItemId() == UID
                && row.getElementCode() == 2 && row.getEnchantTier() == 1 && row.getCharacterId() == ROLE));
        verify(service).refreshEquipped(owner);
        assertEquals(980,ledger.get(CREDIT));
    }

    @Test void ownershipMovementAndPendingChangesRejectWithoutDebit() {
        var s = workshop.session(owner);
        s.preview(2,0);
        when(items.lockOwnedInstance(ROLE, ITEM, UID)).thenReturn(null);
        assertEquals("CHANGED",s.confirm());
        when(items.lockOwnedInstance(ROLE, ITEM, UID)).thenReturn(UID);
        s.preview(2,0);
        when(bag.getItem(MAIN)).thenReturn(null);
        assertEquals("CHANGED",s.confirm());
        when(bag.getItem(MAIN)).thenReturn(sword);
        s.preview(2,0);
        when(enchants.selectOneByQuery(any())).thenReturn(old(2,2));
        assertEquals("CHANGED",s.confirm());
        s.preview(2,0);
        when(owner.isAlive()).thenReturn(false);
        assertEquals("CHANGED",s.confirm());
        assertEquals(1000,ledger.get(CREDIT));
        verify(enchants,never()).insertSelective(any());
        verify(enchants,never()).update(any());
    }

    private static EquipElementEnchantDO old(int code, int tier) {
        return EquipElementEnchantDO.builder().id(850L).characterId(ROLE).inventoryItemId(UID)
                .elementCode((byte) code).enchantTier((byte) tier).elemPower(300).weakMultBonus(45)
                .elemPenetration(100).bonusDmgRatio(20).build();
    }

    @Test void upgradePreservesHighPowerAndRejectsDifferentElement() {
        var old = old(2,3);
        when(enchants.selectListByQuery(any())).thenReturn(List.of(old));
        when(enchants.selectOneByQuery(any())).thenReturn(old);
        when(enchants.update(any())).thenReturn(1);
        state.setUnlockedMask((byte) 3);
        var s = workshop.session(owner);
        assertNull(s.preview(1,0));
        assertEquals(300,s.preview(2,0).after().power());
        assertEquals("OK",s.confirm());
        assertEquals(860,ledger.get(CREDIT));
        assertEquals(220,ledger.get(ENERGY));
        assertEquals(8,ledger.get(SEAL));
        assertEquals(2,ledger.get(STAR));
        verify(enchants).update(argThat(row -> row.getId() == 850L && row.getEnchantTier() == 4
                && row.getElemPower() == 300 && row.getElemPenetration() == 225));
    }

    @Test void noImprovementNoChargeAndCap() {
        assertNull(ArtisanElements.next(new ArtisanElements.Stats(1,80,1500,1500,500)));
        assertNull(ArtisanElements.next(new ArtisanElements.Stats(5,0,0,0,0)));
        assertNull(ArtisanElements.next(new ArtisanElements.Stats(6,80,0,0,0)));
        var stats = new ArtisanElements.Stats(0,0,0,0,0);
        for (int i = 1; i <= 5; i++) {
            var next = ArtisanElements.next(stats);
            assertEquals(i,next.tier());
            assertTrue(next.power() > stats.power() && next.bonus() > stats.bonus());
            stats = next;
        }
        assertEquals(new ArtisanElements.Stats(5,30,300,200,100), stats);
    }

    @Test void grandfatheredHighValuesAreNeverBilledForAnEmptyTier() {
        var high = old(2,1);
        high.setElemPenetration(1500);
        high.setBonusDmgRatio(1500);
        high.setWeakMultBonus(500);
        when(enchants.selectListByQuery(any())).thenReturn(List.of(high));
        var s = workshop.session(owner);
        assertNull(s.preview(2,0));
        assertEquals("CHANGED", s.confirm());
        verify(store, never()).change(anyInt(), anyInt(), any(), any());
        assertEquals(1000, ledger.get(CREDIT));
    }

    @Test void noMoneyOrInvalidSelectionNeverWrites() {
        var s = workshop.session(owner);
        assertNull(s.preview(0,-1));
        assertNull(s.preview(7,-1));
        assertNull(s.preview(2,1));
        assertNull(s.preview(2,-2));
        assertEquals("CHANGED",s.confirm());
        ledger = ArtisanLedger.read(null,null,Instant.now());
        s.preview(2,0);
        assertEquals("SHORT",s.confirm());
        assertEquals(300,ledger.get(ENERGY));
        verifyNoInteractions(items);
    }

    @Test void failedWriteDoesNotPublishOrDebit() {
        var s = workshop.session(owner);
        s.preview(2,0);
        assertEquals("FAILED",s.confirm());
        verify(service,never()).refreshEquipped(any());
        assertEquals(1000,ledger.get(CREDIT));
        verify(bag).unlockInventory();
    }

    @Test void previewAndConfirmationRecoverOutstandingReceiptsBeforeNewDayAndInventoryLock() {
        var s = workshop.session(owner);
        s.preview(1,-1);
        when(states.upsertState(ROLE,(byte) 2,(byte) 3)).thenReturn(1);
        assertEquals("OK",s.confirm());
        var order = inOrder(payouts, store, bag);
        order.verify(payouts).recover(ACCOUNT);
        order.verify(store).load(eq(ACCOUNT),eq(ROLE),any());
        order.verify(payouts).recover(ACCOUNT);
        order.verify(bag).lockInventory();
        order.verify(store).change(eq(ACCOUNT),eq(ROLE),any(),any());
        order.verify(bag).unlockInventory();
    }

    @Test void refreshFailureAfterCommitDoesNotPermitRetry() {
        var s = workshop.session(owner);
        s.preview(2,0);
        when(enchants.insertSelective(any())).thenReturn(1);
        when(service.refreshEquipped(owner)).thenReturn(false);
        assertEquals("REFRESH",s.confirm());
        assertEquals("CHANGED",s.confirm());
        assertEquals(980,ledger.get(CREDIT));
        verify(service,never()).broadcastVisual(any(),anyByte());
    }

    @Test void excludesCashPetsAndUnrelatedRows() {
        assertTrue(ArtisanElements.normalSlot(MAIN));
        assertTrue(ArtisanElements.normalSlot((short)-10));
        assertFalse(ArtisanElements.normalSlot((short)-111));
        assertFalse(ArtisanElements.normalSlot((short)-18));
        when(provider.isCash(ITEM)).thenReturn(true);
        assertTrue(workshop.session(owner).view().pieces().isEmpty());
        when(provider.isCash(ITEM)).thenReturn(false);
        var row = old(2,1);
        row.setCharacterId(ROLE+1);
        when(enchants.selectListByQuery(any())).thenReturn(List.of(row));
        assertTrue(workshop.session(owner).view().pieces().isEmpty());
    }
}
