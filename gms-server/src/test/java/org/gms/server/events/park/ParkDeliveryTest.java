package org.gms.server.events.park;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.constants.game.ExpTable;
import org.gms.net.server.channel.Channel;
import org.gms.scripting.event.EventInstanceManager;
import org.gms.server.ItemInformationProvider;
import org.gms.server.life.Monster;
import org.gms.server.maps.MapleMap;
import org.gms.server.maps.MapManager;
import org.gms.service.InventorySettlement;
import org.gms.support.OfflineSkillContext;
import org.gms.util.Pair;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.gms.server.events.park.ParkCourse.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class ParkDeliveryTest {
    private Character player;
    private Client client;
    private Inventory use, etc;
    private MapleMap lobby;
    private ItemInformationProvider items;
    private final LocalDate sunday = LocalDate.of(2026, 12, 27);

    @BeforeEach void setup() {
        player = mock(Character.class);
        client = mock(Client.class);
        when(player.getClient()).thenReturn(client);
        when(player.ownsTradeSession(client)).thenReturn(true);
        when(client.getPlayer()).thenReturn(player);
        when(player.getAccountId()).thenReturn(7);
        when(player.getId()).thenReturn(77);
        when(player.isLoggedInWorld()).thenReturn(true);
        when(player.isAlive()).thenReturn(true);
        when(player.getLevel()).thenReturn(300);
        when(player.getMaxLevel()).thenReturn(350);
        when(player.getMaxClassLevel()).thenReturn(350);
        var ch = mock(Channel.class);
        var manager = mock(MapManager.class);
        lobby = mock(MapleMap.class);
        when(client.getChannelServer()).thenReturn(ch);
        when(ch.getMapFactory()).thenReturn(manager);
        when(manager.getMap(LOBBY)).thenReturn(lobby);
        when(lobby.getId()).thenReturn(LOBBY);
        when(player.getMapId()).thenReturn(LOBBY);
        when(player.getMap()).thenReturn(lobby);
        items = mock(ItemInformationProvider.class);
        when(items.getSlotMax(eq(client), anyInt())).thenReturn((short)100);
        use = new Inventory(player, InventoryType.USE,(short)4);
        etc = new Inventory(player, InventoryType.ETC,(short)4);
        when(player.getInventory(InventoryType.USE)).thenReturn(use);
        when(player.getInventory(InventoryType.ETC)).thenReturn(etc);
    }

    @Test void actualSixStagesRequireAllExactSpawnCountsAndNoPendingHook() {
        var settlement = new AccountParkSettlement(mock(DataSource.class));
        assertFalse(settlement.supports(FIRST));
        var map = mock(MapleMap.class);
        var event = mock(EventInstanceManager.class);
        when(map.getEventInstance()).thenReturn(event);
        when(map.getOnUserEnter()).thenReturn("mPark_stageEff");
        when(map.getOnFirstUserEnter()).thenReturn("mpark_mobRegen");
        int total = 0;
        for (int stage=0;stage<6;stage++) {
            int id = SECOND + stage * 100;
            var mobs = new ArrayList<Monster>();
            when(map.getAllMonsters()).thenReturn(mobs);
            var counts = AccountParkSettlement.population(stage);
            assertEquals(expected(SECOND,stage), counts.keySet());
            counts.forEach((mobId,count) -> {
                for (int i=0; i<count; ++i) {
                    var mob = mock(Monster.class);
                    when(mob.getId()).thenReturn(mobId);
                    when(mob.getMap()).thenReturn(map);
                    when(mob.isAlive()).thenReturn(true);
                    mobs.add(mob);
                }
            });
            total += mobs.size();
            for (int slot=0; slot<SLOTS; slot++) {
                when(map.getId()).thenReturn(id+slot);
                assertTrue(settlement.waveReady(SECOND,stage,map));
            }
            assertFalse(settlement.waveCleared(SECOND,stage,map));
            mobs.removeLast();
            assertFalse(settlement.waveReady(SECOND,stage,map));
            mobs.clear();
            assertTrue(settlement.waveCleared(SECOND,stage,map));
            when(map.getId()).thenReturn(id+16);
            assertFalse(settlement.waveCleared(SECOND,stage,map));
        }
        assertEquals(93,total);
        when(map.getId()).thenReturn(SECOND+500);
        when(map.getOnFirstUserEnter()).thenReturn("mPark_summonBoss");
        assertFalse(settlement.waveCleared(SECOND,5,map));
        assertFalse(settlement.waveCleared(FIRST,5,map));
    }

    @Test void exactWeightedItemsCoinRoundingAndTwoSaturdayDraws() {
        var all = new HashSet<Integer>();
        for (int day=0; day<7; day++) {
            int item = FIRST_BOX+day;
            all.addAll(ParkGifts.required(item));
            var gifts = ParkGifts.draw(item, 239, bound -> bound-1);
            assertEquals(day == 6 ? 3 : 2,gifts.size());
            assertEquals(4310020, gifts.getFirst().getItemId());
            assertEquals(7,gifts.getFirst().getQuantity());
            assertEquals(new int[]{5,1,1,1,5,2,3}[day],gifts.get(1).getQuantity());
            if (day==6) {
                assertEquals(4443300,gifts.get(2).getItemId());
                assertEquals(2,gifts.get(2).getQuantity());
            }
        }
        assertEquals(24,all.size());
        for (int i=0;i<8;i++) {
            int index=i;
            assertEquals(i<6 ? 2022799-i : 2435052,
                    ParkGifts.draw(FIRST_BOX+3,300, bound -> index).get(1).getItemId());
        }
        assertThrows(IllegalArgumentException.class, () -> ParkGifts.draw(1,300,bound -> 0));
    }

    @Test void levelExperienceAndItemOnlyTiersRespectServerCap() {
        when(player.getLevel()).thenReturn(274);
        ParkDelivery.progress(player, AccountParkSettlement.member(player), Runnable::run);
        verify(player).levelUp(eq(false),any());
        when(player.getLevel()).thenReturn(275);
        ParkDelivery.progress(player, AccountParkSettlement.member(player), Runnable::run);
        verify(player).setExp(ExpTable.getExpNeededForLevel(275) / 5);
        when(player.getLevel()).thenReturn(299);
        when(player.getExp()).thenReturn(ExpTable.getExpNeededForLevel(299)-1);
        ParkDelivery.progress(player, AccountParkSettlement.member(player), Runnable::run);
        verify(player).levelUp(eq(true),any());
        clearInvocations(player);
        when(player.getLevel()).thenReturn(300);
        ParkDelivery.progress(player, AccountParkSettlement.member(player), Runnable::run);
        when(player.getLevel()).thenReturn(220);
        when(player.getMaxLevel()).thenReturn(220);
        ParkDelivery.progress(player, AccountParkSettlement.member(player), Runnable::run);
        verify(player, never()).levelUp(anyBoolean(),any());
        verify(player, never()).setExp(anyLong());
    }

    @Test void allSaturdayPairsIncludingSameStackMustFitBeforeDrawing() {
        var pairs = new HashSet<String>();
        var actual = ParkGifts.prepare(FIRST_BOX+6,300, prizes -> {
            assertEquals(10,prizes.get(0).getQuantity());
            assertEquals(3,prizes.get(1).getQuantity());
            assertEquals(2,prizes.get(2).getQuantity());
            return pairs.add(prizes.get(1).getItemId() + "/" + prizes.get(2).getItemId());
        }, bound -> bound-1);
        assertEquals(16*16,pairs.size());
        assertTrue(pairs.contains("2435738/2435738"));
        assertEquals(3,actual.size());
        assertNull(ParkGifts.prepare(FIRST_BOX+6,300,
                prizes -> prizes.get(1).getItemId() != prizes.get(2).getItemId(),
                bound -> fail("must not draw before verifying duplicate stacks")));
        assertNull(ParkGifts.prepare(FIRST_BOX+2,300, prizes -> prizes.get(1).getItemId() == 2430683,
                bound -> fail("one available outcome must not enable a selective redraw")));
    }

    @Test void selectiveStackSpaceIsNotAFreeReroll() {
        int box = FIRST_BOX+2;
        use.setSlotLimit(2);
        use.addItem(ParkGifts.stack(box,1));
        use.addItem(ParkGifts.stack(2430683,1));
        try (var ii = mockStatic(ItemInformationProvider.class); var gifts = mockStatic(ParkGifts.class,CALLS_REAL_METHODS)) {
            ii.when(ItemInformationProvider::getInstance).thenReturn(items);
            gifts.when(() -> ParkGifts.ready(box)).thenReturn(true);
            assertEquals("SPACE",ParkDelivery.open(player,box));
            assertEquals(1,use.countById(box));
            assertEquals(1,use.countById(2430683));
            assertEquals(0,etc.countById(4310020));
            verify(player,never()).saveInventory(any());
        }
    }

    private ParkLedger.Ticket ticket() {
        return new ParkLedger.Ticket(UUID.randomUUID(), sunday, AccountParkSettlement.member(player), FIRST_BOX, 2);
    }

    private Connection connection(ParkLedger.Ticket ticket) throws Exception {
        var con = mock(Connection.class);
        var lock = mock(PreparedStatement.class);
        var row = mock(ResultSet.class);
        var update = mock(PreparedStatement.class);
        when(con.prepareStatement(endsWith("FOR UPDATE"))).thenReturn(lock);
        when(lock.executeQuery()).thenReturn(row);
        when(row.next()).thenReturn(true);
        when(row.getString(1)).thenReturn(ticket.run().toString());
        when(row.getDate(2)).thenReturn(Date.valueOf(ticket.day()));
        when(row.getInt(3)).thenReturn(ticket.member().level());
        when(row.getLong(4)).thenReturn(ticket.member().bonus());
        when(row.getInt(5)).thenReturn(ticket.item());
        when(row.getInt(6)).thenReturn(ticket.quantity());
        when(con.prepareStatement(startsWith("UPDATE monster_park_reward"))).thenReturn(update);
        when(update.executeUpdate()).thenReturn(1);
        return con;
    }

    private void emulateSave(Connection con) {
        when(player.saveInventory(any())).thenAnswer(inv -> {
            InventorySettlement receipt = inv.getArgument(0);
            assertTrue(receipt.matches(player));
            var saved = new ArrayList<Pair<Item,InventoryType>>();
            for (var invBag : List.of(use,etc)) for (var item : invBag.list())
                saved.add(new Pair<>(item,invBag.getType()));
            receipt.beforeSave(con);
            assertTrue(receipt.project(saved));
            receipt.write(con,player);
            assertTrue(receipt.complete(player));
            assertFalse(receipt.complete(player));
            return true;
        });
    }

    @Test void personalReceiptCannotBeRedirectedOrGrantedWithoutSpace() throws Exception {
        var ticket = ticket();
        try (var ii = mockStatic(ItemInformationProvider.class)) {
            ii.when(ItemInformationProvider::getInstance).thenReturn(items);
            synchronized (player) {
                when(player.getId()).thenReturn(78);
                assertEquals("PARTY",ParkDelivery.deliver(player,ticket));
                when(player.getId()).thenReturn(77);
                use.setSlotLimit(0);
                assertEquals("SPACE",ParkDelivery.deliver(player,ticket));
                verify(player,never()).saveInventory(any());
                use.setSlotLimit(4);
                emulateSave(connection(ticket));
                assertEquals("DELIVERED",ParkDelivery.deliver(player,ticket));
                assertEquals(2,use.countById(FIRST_BOX));
            }
        }
    }

    @Test void unknownSaveResultFreezesPreviousCharacterInsteadOfRetryingProgress() {
        when(player.getLevel()).thenReturn(230);
        var delivered = deferExternalNotifications();
        var ticket = ticket();
        try (var ii = mockStatic(ItemInformationProvider.class)) {
            ii.when(ItemInformationProvider::getInstance).thenReturn(items);
            synchronized (player) {
                assertEquals("UNAVAILABLE", ParkDelivery.deliver(player,ticket));
                assertEquals(0,use.countById(FIRST_BOX));
                verify(player).requireInventoryReload();
                verify(client).closeSession();
                assertEquals(0,delivered.get());
            }
        }
    }

    private AtomicInteger deferExternalNotifications() {
        var delivered = new AtomicInteger();
        doAnswer(inv -> {
            Consumer<Runnable> queue = inv.getArgument(1);
            queue.accept(() -> {
                assertEquals(2,use.countById(FIRST_BOX));
                assertEquals(0,delivered.getAndIncrement());
                throw new IllegalStateException();
            });
            queue.accept(() -> assertEquals(1,delivered.getAndIncrement()));
            return null;
        }).when(player).levelUp(eq(false),any());
        return delivered;
    }

    @Test void committedLevelNotificationsRunOnceInOrderEvenIfOneFails() throws Exception {
        when(player.getLevel()).thenReturn(230);
        var delivered = deferExternalNotifications();
        var ticket = ticket();
        try (var ii = mockStatic(ItemInformationProvider.class)) {
            ii.when(ItemInformationProvider::getInstance).thenReturn(items);
            emulateSave(connection(ticket));
            synchronized (player) {
                assertEquals("DELIVERED",ParkDelivery.deliver(player,ticket));
            }
            assertEquals(2,delivered.get());
            verify(player).saveInventory(any());
            verify(client,never()).closeSession();
        }
    }

    @Test void failedBoxExchangeConsumesNothingAndSuccessIsCoupledToInventorySave() throws Exception {
        int box = FIRST_BOX + 4;
        use.addItem(ParkGifts.stack(box,1));
        try (var ii = mockStatic(ItemInformationProvider.class); var gifts = mockStatic(ParkGifts.class,CALLS_REAL_METHODS)) {
            ii.when(ItemInformationProvider::getInstance).thenReturn(items);
            gifts.when(() -> ParkGifts.ready(box)).thenReturn(true);
            etc.setSlotLimit(0);
            assertEquals("SPACE",ParkDelivery.open(player,box));
            assertEquals(1,use.countById(box));
            verify(player,never()).saveInventory(any());
            etc.setSlotLimit(4);
            assertEquals("UNAVAILABLE",ParkDelivery.open(player,box));
            assertEquals(1,use.countById(box));
            assertEquals(0,etc.countById(4310020));
            emulateSave(mock(Connection.class));
            assertEquals("DELIVERED",ParkDelivery.open(player,box));
            assertEquals(0,use.countById(box));
            assertEquals(10,etc.countById(4310020));
            assertEquals(5,use.countById(2432970));
            assertEquals("NONE",ParkDelivery.open(player,box));
        }
    }
}
