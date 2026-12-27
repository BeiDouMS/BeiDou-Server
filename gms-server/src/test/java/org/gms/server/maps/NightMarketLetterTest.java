package org.gms.server.maps;

import com.oracle.truffle.js.scriptengine.GraalJSScriptEngine;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.constants.inventory.ItemConstants;
import org.gms.manager.ServerManager;
import org.gms.scripting.npc.NPCConversationManager;
import org.gms.server.ItemInformationProvider;
import org.gms.server.life.NPC;
import org.gms.support.OfflineGameContext;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedStatic;
import org.springframework.context.ApplicationContext;

import javax.script.ScriptContext;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class NightMarketLetterTest {
    @BeforeAll static void initDialogue() throws ClassNotFoundException {
        try (var manager = mockStatic(ServerManager.class)) {
            var context = mock(ApplicationContext.class);
            manager.when(ServerManager::getApplicationContext).thenReturn(context);
            Class.forName(NPCConversationManager.class.getName());
        }
    }

    private static final int LETTER = 4031295, KEY = 4031303;
    private final NPCConversationManager cm = mock(NPCConversationManager.class);
    private final Character p = mock(Character.class);
    private final Client c = mock(Client.class);
    private final MapleMap home = mock(MapleMap.class);
    private final NPC maya = mock(NPC.class);
    private final Inventory bag = new Inventory(p, InventoryType.ETC, (short) 2);
    private final Item letter = new Item(LETTER, (short) 1, (short) 1);
    private final ItemInformationProvider data = mock(ItemInformationProvider.class);
    private MockedStatic<ItemInformationProvider> items;
    private MockedStatic<PacketCreator> packets;

    @BeforeEach void prepare() {
        items = mockStatic(ItemInformationProvider.class);
        packets = mockStatic(PacketCreator.class);
        items.when(ItemInformationProvider::getInstance).thenReturn(data);
        when(data.itemExists(KEY)).thenReturn(true);
        when(cm.getPlayer()).thenReturn(p);
        when(cm.getNpc()).thenReturn(1012101);
        when(cm.getNpcObjectId()).thenReturn(72);
        when(c.getCM()).thenReturn(cm);
        when(c.getPlayer()).thenReturn(p);
        when(p.getClient()).thenReturn(c);
        when(p.getMap()).thenReturn(home);
        when(p.getMapId()).thenReturn(100000001);
        when(home.getId()).thenReturn(100000001);
        when(home.getMapObject(72)).thenReturn(maya);
        when(maya.getId()).thenReturn(1012101);
        when(p.isAlive()).thenReturn(true);
        when(p.isLoggedInWorld()).thenReturn(true);
        when(p.getQuestStatus(8602)).thenReturn((byte) 1);
        when(p.getQuestStatus(8603)).thenReturn((byte) 1);
        when(p.getInventory(InventoryType.ETC)).thenReturn(bag);
        letter.setFlag(ItemConstants.UNTRADEABLE);
        bag.addItemFromDB(letter);
    }

    @AfterEach void release() {
        packets.close();
        items.close();
    }

    @Test void swapUsesTheLetterSlotWhenFullAndCannotReplay() {
        Item other = new Item(4000000, (short) 2, (short) 99);
        bag.addItemFromDB(other);
        assertTrue(bag.isFull());
        assertTrue(NightMarketLetter.offer(cm));
        assertTrue(NightMarketLetter.exchange(cm));
        assertEquals(KEY, bag.getItem((short) 1).getItemId());
        assertEquals(1, bag.countById(KEY));
        assertSame(other, bag.getItem((short) 2));
        assertEquals(0, bag.countById(LETTER));
        assertFalse(NightMarketLetter.offer(cm));
        assertFalse(NightMarketLetter.exchange(cm));
        packets.verify(() -> PacketCreator.getShowItemGain(LETTER, (short) -1, true));
        packets.verify(() -> PacketCreator.getShowItemGain(KEY, (short) 1, true));
    }

    @Test void stackNeedsSpaceAndConsumesOnlyOneLetter() {
        letter.setQuantity((short) 2);
        bag.addItemFromDB(new Item(4000000, (short) 2, (short) 1));
        assertFalse(NightMarketLetter.exchange(cm));
        assertEquals(2, bag.countById(LETTER));
        assertEquals(0, bag.countById(KEY));
        bag.removeSlot((short) 2);
        assertTrue(NightMarketLetter.exchange(cm));
        assertFalse(NightMarketLetter.exchange(cm));
        assertEquals(1, bag.countById(LETTER));
        assertEquals(1, bag.countById(KEY));
    }

    @Test void noPartialDeliveryWhenContextOrResourcesChanged() {
        assertTrue(NightMarketLetter.offer(cm));
        when(data.itemExists(KEY)).thenReturn(false);
        assertFalse(NightMarketLetter.exchange(cm));
        when(data.itemExists(KEY)).thenReturn(true);
        when(c.getCM()).thenReturn(null);
        assertFalse(NightMarketLetter.exchange(cm));
        when(c.getCM()).thenReturn(cm);
        when(home.getMapObject(72)).thenReturn(null);
        assertFalse(NightMarketLetter.exchange(cm));
        when(home.getMapObject(72)).thenReturn(maya);
        when(maya.getId()).thenReturn(9330005);
        assertFalse(NightMarketLetter.exchange(cm));
        when(maya.getId()).thenReturn(1012101);
        when(p.getMapId()).thenReturn(100000000);
        assertFalse(NightMarketLetter.exchange(cm));
        assertSame(letter, bag.getItem((short) 1));
        assertEquals(0, bag.countById(KEY));
    }

    @Test void unrelatedQuestAndStaleDialogCannotConsumeTheLetter() {
        when(p.getQuestStatus(8602)).thenReturn((byte) 2);
        assertFalse(NightMarketLetter.offer(cm));
        when(p.getQuestStatus(8602)).thenReturn((byte) 1);
        when(p.getQuestStatus(8603)).thenReturn((byte) 0);
        when(p.getQuestStatus(8610)).thenReturn((byte) 1);
        assertFalse(NightMarketLetter.offer(cm));
        when(p.getQuestStatus(8603)).thenReturn((byte) 1, (byte) 2);
        assertFalse(NightMarketLetter.exchange(cm));
        assertEquals(1, bag.countById(LETTER));
        assertEquals(0, bag.countById(KEY));
        verify(p, never()).getQuestStatus(8610);
    }

    @Test void lockContentionDoesNotConsumeOrBlock() throws Exception {
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(1);
        Thread holder = new Thread(() -> {
            bag.lockInventory();
            try {
                locked.countDown();
                done.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } finally {
                bag.unlockInventory();
            }
        });
        holder.start();
        try {
            assertTrue(locked.await(5, TimeUnit.SECONDS));
            assertFalse(NightMarketLetter.exchange(cm));
        } finally {
            done.countDown();
            holder.join();
        }
        assertEquals(1, bag.countById(LETTER));
        assertEquals(0, bag.countById(KEY));
    }

    @Test void englishDialogueUsesNativeButtons() throws Exception {
        checkDialog("scripts");
    }

    @Test void chineseDialogueUsesNativeButtons() throws Exception {
        checkDialog("scripts-zh-CN");
    }

    private void checkDialog(String locale) throws Exception {
        try (var js = GraalJSScriptEngine.create()) {
            var bindings = js.getBindings(ScriptContext.ENGINE_SCOPE);
            bindings.put("polyglot.js.allowHostAccess", true);
            bindings.put("polyglot.js.allowHostClassLookup", true);
            js.put("cm", cm);
            js.eval(Files.readString(Path.of(locale, "npc/1012101.js")));
            when(p.getQuestStatus(8603)).thenReturn((byte) 0);
            js.eval("start(); action(1,0,0);");
            verify(cm).sendDefault();
            verify(cm).dispose();
            when(p.getQuestStatus(8603)).thenReturn((byte) 1);
            js.eval("start(); action(0,1,0); start(); action(1,4,0);");
            assertEquals(1, bag.countById(LETTER));
            js.invokeFunction("start");
            when(p.isChangingMaps()).thenReturn(true);
            js.invokeFunction("action", (byte) 1, (byte) 1, -1);
            assertEquals(1, bag.countById(LETTER));
            when(p.isChangingMaps()).thenReturn(false);
            js.invokeFunction("start");
            js.invokeFunction("action", (byte) 1, (byte) 1, -1);
            js.eval("action(1,1,-1); start();");
            verify(cm, times(4)).sendYesNo(contains("#t4031295#"));
            verify(cm, times(2)).sendDefault();
            verify(cm).sendOk(contains("#p9330005#"));
            assertEquals(1, bag.countById(KEY));
            assertEquals(0, bag.countById(LETTER));
        }
    }
}
