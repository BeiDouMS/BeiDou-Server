package org.gms.server.events.park;

import com.oracle.truffle.js.scriptengine.GraalJSScriptEngine;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.manager.ServerManager;
import org.gms.net.server.PlayerStorage;
import org.gms.net.server.channel.Channel;
import org.gms.net.server.world.Party;
import org.gms.net.server.world.PartyCharacter;
import org.gms.property.ServiceProperty;
import org.gms.scripting.event.EventInstanceManager;
import org.gms.scripting.event.EventManager;
import org.gms.scripting.map.MapScriptMethods;
import org.gms.scripting.npc.NPCConversationManager;
import org.gms.scripting.portal.PortalPlayerInteraction;
import org.gms.server.ItemInformationProvider;
import org.gms.server.TimerManager;
import org.gms.server.life.Monster;
import org.gms.server.maps.MapManager;
import org.gms.server.maps.MapleMap;
import org.gms.server.maps.Portal;
import org.gms.support.OfflineSkillContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.context.ApplicationContext;

import javax.script.ScriptContext;
import java.awt.Point;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.gms.server.events.park.ParkCourse.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class MonsterParkTest {
    private Channel channel;
    private Party party;
    private Character one, two;
    private MapleMap lobby;
    private EventManager manager;
    private EventInstanceManager event;
    private ParkSettlement rewards;
    private MonsterPark service;
    private final Map<Character, MapleMap> current = new HashMap<>();
    private final Map<Character, EventInstanceManager> joined = new HashMap<>();
    private final Map<String, Object> props = new HashMap<>();
    private final List<MapleMap> fields = new ArrayList<>();
    private final List<List<Monster>> monsters = new ArrayList<>();
    private final List<Portal> exits = new ArrayList<>();

    @BeforeEach void setup() throws Exception {
        try (var sm = mockStatic(ServerManager.class)) {
            var ctx = mock(ApplicationContext.class);
            when(ctx.getBean(ServiceProperty.class)).thenReturn(new ServiceProperty());
            sm.when(ServerManager::getApplicationContext).thenReturn(ctx);
            channel = mock(Channel.class);
            var storage = mock(PlayerStorage.class);
            var maps = mock(MapManager.class);
            when(channel.getPlayerStorage()).thenReturn(storage);
            when(channel.getMapFactory()).thenReturn(maps);
            manager = mock(EventManager.class);
            event = mock(EventInstanceManager.class);
        }
        lobby = map(LOBBY);
        Portal back = gate(1, "sp", "");
        when(lobby.getPortal(1)).thenReturn(back);
        when(channel.getMapFactory().getMap(LOBBY)).thenReturn(lobby);
        party = mock(Party.class);
        when(party.getMembers()).thenReturn(new ArrayList<>());
        when(party.getLeaderId()).thenReturn(1);
        when(manager.getName()).thenReturn("MonsterPark");
        when(manager.getChannelServer()).thenReturn(channel);
        when(manager.newInstance(anyString())).thenReturn(event);
        when(event.getTimeLeft()).thenReturn(450000L);
        when(event.getObjectProperty(anyString())).thenAnswer(a -> props.get(a.getArgument(0)));
        doAnswer(a -> props.put(a.getArgument(0), a.getArgument(1))).when(event).setObjectProperty(anyString(), any());
        doAnswer(a -> joined.put(a.getArgument(0), event)).when(event).registerPlayer(any(), eq(false));
        doAnswer(a -> joined.remove((Character) a.getArgument(0))).when(event).unregisterPlayer(any());
        one = member(1);
        two = member(2);
        rewards = mock(ParkSettlement.class);
        when(rewards.supports(SECOND)).thenReturn(true);
        when(rewards.waveReady(eq(SECOND), anyInt(), any())).thenReturn(true);
        when(rewards.waveCleared(eq(SECOND), anyInt(), any())).thenReturn(true);
        when(rewards.complete(any())).thenReturn(true);
        service = new MonsterPark(() -> rewards, item -> true);
        for (int i = 0; i < STAGES; i++) {
            int id = SECOND + i*100;
            MapleMap m = map(id);
            fields.add(m);
            when(m.getEventInstance()).thenReturn(event);
            when(event.getMapInstance(id)).thenReturn(m);
            Portal entrance = gate(0, "sp", "");
            when(m.getPortal(0)).thenReturn(entrance);
            String name = isFinal(i) ? "final00" : "next00";
            Portal exit = gate(1, name, isFinal(i) ? "mPark_final" : "mPark_nextStage");
            exits.add(exit);
            when(m.getPortal(1)).thenReturn(exit);
            when(m.getPortal(name)).thenReturn(exit);
            List<Monster> wave = new ArrayList<>();
            for (int mobId : expected(SECOND, i)) {
                Monster mob = mock(Monster.class);
                when(mob.getMap()).thenReturn(m);
                when(mob.getId()).thenReturn(mobId);
                when(mob.isAlive()).thenReturn(true);
                wave.add(mob);
            }
            monsters.add(wave);
            when(m.getAllMonsters()).thenReturn(wave);
        }
    }

    private Character member(int id) {
        Character p = mock(Character.class);
        Client c = mock(Client.class);
        when(p.getClient()).thenReturn(c);
        when(c.getPlayer()).thenReturn(p);
        when(c.getChannelServer()).thenReturn(channel);
        when(c.getEventManager("MonsterPark")).thenReturn(manager);
        when(c.isSessionActive()).thenReturn(true);
        when(channel.getPlayerStorage().getCharacterById(id)).thenReturn(p);
        when(p.getId()).thenReturn(id);
        when(p.getAccountId()).thenReturn(id+20);
        when(p.isAlive()).thenReturn(true);
        when(p.isLoggedInWorld()).thenReturn(true);
        when(p.getLevel()).thenReturn(220);
        when(p.getParty()).thenReturn(party);
        var member = mock(PartyCharacter.class);
        when(member.getPlayer()).thenReturn(p);
        when(member.isOnline()).thenReturn(true);
        when(party.getMemberById(id)).thenReturn(member);
        party.getMembers().add(member);
        current.put(p,lobby);
        when(p.getMap()).thenAnswer(a -> current.get(p));
        when(p.getMapId()).thenAnswer(a -> current.get(p).getId());
        when(p.getEventInstance()).thenAnswer(a -> joined.get(p));
        when(event.getPlayerById(id)).thenAnswer(a -> joined.get(p) == event ? p : null);
        doAnswer(a -> {
            MapleMap dest = a.getArgument(0);
            if (dest == lobby) assertNull(p.getEventInstance(), "private lobby");
            if (joined.containsKey(p)) MonsterPark.changed(event, p, dest.getId());
            var previous = current.put(p, dest);
            if (dest != lobby) MonsterPark.firstEntry(p);
            return previous;
        }).when(p).changeMap(any(MapleMap.class), any(Portal.class));
        return p;
    }

    private static MapleMap map(int id) {
        var result = mock(MapleMap.class);
        when(result.getId()).thenReturn(id);
        return result;
    }

    private static Portal gate(int id, String name, String script) {
        var p = mock(Portal.class);
        when(p.getId()).thenReturn(id);
        when(p.getName()).thenReturn(name);
        when(p.getScriptName()).thenReturn(script);
        when(p.getPosition()).thenReturn(new Point());
        when(p.getPortalStatus()).thenReturn(true);
        return p;
    }

    private void start() {
        assertEquals("STARTED",service.admit(one,SECOND,true));
        verify(event).startEventTimer(1200000L);
        assertSame(event,one.getEventInstance());
        assertSame(event,two.getEventInstance());
    }

    private void kill(int index) {
        for (Monster m : monsters.get(index)) {
            when(m.isAlive()).thenReturn(false);
            MonsterPark.killed(event,m,true);
        }
        monsters.get(index).clear();
    }

    @Test void verifiedFamilyHasTwentyThreeTimesSixTimesSixteenFieldsOnly() {
        int valid = 0;
        for (int id = 952000000; id < 955000000; ++id) if (isField(id)) valid++;
        assertEquals(2208, valid);
        assertFalse(isField(954060016));
        assertFalse(isField(954060600));
        assertFalse(isField(951000000));
        assertFalse(offered(952020000));
        assertTrue(offered(FIRST));
        assertTrue(offered(SECOND));
        for (int i=0;i<7;i++) assertEquals(2434745+i, box(LocalDate.of(2026,12,27).plusDays(i)));
    }

    @Test void unavailableBoxesOrLedgerNeverCreateOrConsume() throws Exception {
        assertEquals("BOX",new MonsterPark(() -> rewards, item -> item != FIRST_BOX+3).admit(one,SECOND,true));
        assertEquals("CONTRACT",new MonsterPark(() -> null, item -> true).admit(one,SECOND,true));
        assertEquals("CONTRACT",service.admit(one,FIRST,true));
        assertEquals("FIELD",service.admit(one,952020000,true));
        when(rewards.completed(eq(22),any())).thenReturn(DAILY);
        assertEquals("LIMIT",service.admit(one,SECOND,true));
        verify(manager, never()).newInstance(anyString());
        verify(rewards,never()).complete(any());
    }

    @Test void allMembersMustBePresentAndInLevelRange() {
        assertEquals("LEADER",service.admit(two,SECOND,true));
        when(two.getLevel()).thenReturn(199);
        assertEquals("LEVEL",service.admit(one,SECOND,true));
        when(two.getLevel()).thenReturn(200);
        assertEquals("READY",service.admit(one,SECOND,false));
        current.put(two,map(LOBBY));
        assertEquals("PARTY",service.admit(one,SECOND,true));
        current.put(two,lobby);
        when(two.getClient().getChannelServer()).thenReturn(null);
        assertEquals("PARTY",service.admit(one,SECOND,true));
        verifyNoInteractions(event);
    }

    @Test void missingLastWaveReleasesReservationAndDoesNotMoveAnyone() {
        List<Monster> saved = List.copyOf(monsters.get(5));
        monsters.get(5).clear();
        assertEquals("FIELD",service.admit(one,SECOND,true));
        verify(event).dispose();
        assertTrue(joined.isEmpty());
        assertSame(lobby,one.getMap());
        monsters.get(5).addAll(saved);
        start();
    }

    @Test void anIncompleteScriptedWaveBlocksEvenOnAnEmptyField() {
        start();
        kill(0);
        when(rewards.waveCleared(SECOND, 0, fields.get(0))).thenReturn(false);
        assertEquals("MONSTERS",MonsterPark.advance(one,exits.get(0),false));
        assertSame(fields.get(0),two.getMap());
        verify(rewards,never()).complete(any());
        MonsterPark.end(event,null);
    }

    @Test void sixRealTransitionsThenOnlyOneReceiptAndReturn() {
        when(rewards.complete(any())).thenAnswer(a -> MonsterPark.authorized(a.getArgument(0)));
        when(rewards.claim(eq(one),any(UUID.class))).thenThrow(new IllegalStateException());
        start();
        for (int i=0;i<6;i++) {
            assertEquals(i+1,MonsterPark.stage(one));
            assertSame(fields.get(i),two.getMap());
            assertEquals("MONSTERS",MonsterPark.advance(one,exits.get(i),isFinal(i)));
            kill(i);
            assertEquals(isFinal(i) ? "CLEARED" : "MOVED",MonsterPark.advance(two,exits.get(i),isFinal(i)));
        }
        verify(rewards).complete(argThat(r -> r.dailyLimit()==10 && r.course()==SECOND &&
                r.quantity()==2 && r.rewardItem()==box(r.day()) && r.roster().equals(List.of(one,two))));
        verify(rewards).claim(eq(one),any(UUID.class));
        verify(rewards).claim(eq(two),any(UUID.class));
        assertSame(lobby,one.getMap());
        assertSame(lobby,two.getMap());
        assertEquals("OUTSIDE",MonsterPark.advance(one,exits.get(5),true));
        verify(event).dispose();
        verifyNoMoreInteractionsAfterClose();
    }

    private void verifyNoMoreInteractionsAfterClose() {
        MonsterPark.end(event,null);
        verify(event,times(1)).dispose();
    }

    @Test void waitsForClientAckAndDoesNotFollowAPlayerOutOfTheLobby() {
        UUID run = UUID.randomUUID();
        var manager = mock(TimerManager.class);
        List<Runnable> pending = new ArrayList<>();
        when(manager.schedule(any(),eq(500L))).thenAnswer(a -> { pending.add(a.getArgument(0)); return null; });
        try (var timer = mockStatic(TimerManager.class)) {
            timer.when(TimerManager::getInstance).thenReturn(manager);
            when(one.isChangingMaps()).thenReturn(true);
            when(two.isChangingMaps()).thenReturn(true);
            service.afterReturn(rewards,one,run,2);
            service.afterReturn(rewards,two,run,2);
            verify(rewards,never()).claim(any(),any());
            current.put(two,fields.getFirst());
            pending.removeFirst().run();
            pending.removeFirst().run();
            assertEquals(1,pending.size());
            when(one.isChangingMaps()).thenReturn(false);
            pending.removeFirst().run();
            verify(rewards).claim(one,run);
            verify(rewards,never()).claim(eq(two),any());
            when(one.isChangingMaps()).thenReturn(true);
            service.afterReturn(rewards,one,run,0);
            assertTrue(pending.isEmpty());
        }
    }

    @Test void pendingRewardAndMissingStageCallbacksBlockNewAttempts() {
        when(rewards.pending(two)).thenReturn(true);
        assertEquals("PENDING", service.admit(one, SECOND, true));
        verifyNoInteractions(event);
        when(rewards.pending(two)).thenReturn(false);
        for (var p : List.of(one,two)) {
            doAnswer(a -> current.put(p,a.getArgument(0))).when(p).changeMap(any(MapleMap.class), any(Portal.class));
        }
        assertEquals("FIELD", service.admit(one, SECOND, true));
        verify(event).dispose();
        verify(rewards,never()).complete(any());
    }

    @Test void neitherEmptyMapNorAnUncreditedKillOrForeignPortalCanSkip() {
        start();
        var mob = monsters.get(0).get(0);
        when(mob.isAlive()).thenReturn(false);
        monsters.get(0).clear();
        MonsterPark.killed(event,mob,false);
        MonsterPark.killed(mock(EventInstanceManager.class),mob,true);
        assertEquals("MONSTERS",MonsterPark.advance(one,exits.get(0),false));
        MonsterPark.killed(event,mob,true);
        assertEquals("OUTSIDE",MonsterPark.advance(one,exits.get(1),false));
        assertEquals("OUTSIDE",MonsterPark.advance(two,exits.get(0),true));
        assertEquals("MOVED",MonsterPark.advance(one,exits.get(0),false));
        verify(rewards,never()).complete(any());
    }

    @Test void exitOrTimeoutReleasesEveryone() {
        start();
        assertTrue(MonsterPark.exit(two));
        assertTrue(joined.isEmpty());
        assertSame(lobby,one.getMap());
        verifyNoMoreInteractionsAfterClose();
        verify(rewards,never()).complete(any());
    }

    @Test void disconnectRemovesBothButDoesNotTeleportDisconnectedCharacter() {
        start();
        MonsterPark.end(event,two);
        assertSame(fields.get(0),two.getMap());
        assertSame(lobby,one.getMap());
        assertTrue(joined.isEmpty());
        verifyNoMoreInteractionsAfterClose();
    }

    @Test void stalePartyOrExpiredTimerRejects() {
        start();
        kill(0);
        when(event.getTimeLeft()).thenReturn(0L);
        assertEquals("PARTY",MonsterPark.advance(one,exits.get(0),false));
        assertTrue(joined.isEmpty());
        verify(rewards,never()).complete(any());
    }

    @Test void rosterChangeCancelsWithoutAward() {
        start();
        kill(0);
        when(party.getLeaderId()).thenReturn(2);
        assertEquals("PARTY",MonsterPark.advance(two,exits.get(0),false));
        assertTrue(joined.isEmpty());
        verify(rewards,never()).complete(any());
    }

    @Test void refusalOrExceptionOnFinalReceiptReturnsBothOnce() {
        start();
        for (int i=0;i<5;i++) {
            kill(i);
            assertEquals("MOVED",MonsterPark.advance(two,exits.get(i),false));
        }
        kill(5);
        when(rewards.complete(any())).thenReturn(false);
        assertEquals("REJECTED",MonsterPark.advance(one,exits.get(5),true));
        assertEquals("OUTSIDE",MonsterPark.advance(one,exits.get(5),true));
        verify(rewards).complete(any());
        assertSame(lobby,two.getMap());
        assertTrue(joined.isEmpty());
    }

    @Test void failedTransitionRollsBackWholeTeam() {
        start();
        kill(0);
        doNothing().when(two).changeMap(eq(fields.get(1)),any(Portal.class));
        assertEquals("FIELD",MonsterPark.advance(one,exits.get(0),false));
        assertSame(lobby,one.getMap());
        assertSame(lobby,two.getMap());
        verify(event).dispose();
    }

    @Test void concurrentExitCannotGrantTwice() throws Exception {
        start();
        for (int i=0;i<5;i++) {
            kill(i);
            assertEquals("MOVED",MonsterPark.advance(one,exits.get(i),false));
        }
        kill(5);
        CountDownLatch started = new CountDownLatch(1), finish = new CountDownLatch(1);
        when(rewards.complete(any())).thenAnswer(a -> {
            started.countDown();
            return finish.await(5, TimeUnit.SECONDS);
        });
        var executor = Executors.newSingleThreadExecutor();
        try {
            var first = executor.submit(() -> MonsterPark.advance(one,exits.get(5),true));
            assertTrue(started.await(5, TimeUnit.SECONDS));
            assertEquals("BUSY",MonsterPark.advance(two,exits.get(5),true));
            finish.countDown();
            assertEquals("CLEARED",first.get(5,TimeUnit.SECONDS));
        } finally {
            finish.countDown();
            executor.shutdownNow();
        }
        verify(rewards, times(1)).complete(any());
    }

    @Test void bothScriptTreesLoadAndDispatchTheRealLifecycle() throws Exception {
        try (var items = mockStatic(ItemInformationProvider.class);
             var sm = mockStatic(ServerManager.class)) {
            var ctx = mock(ApplicationContext.class);
            sm.when(ServerManager::getApplicationContext).thenReturn(ctx);
            var provider = mock(ItemInformationProvider.class);
            items.when(ItemInformationProvider::getInstance).thenReturn(provider);
            exerciseScripts();
        }
    }

    @Test void routeLabelsSurviveMissingMapStringsInBothLanguages() throws Exception {
        for (String locale : List.of("scripts", "scripts-zh-CN")) {
            try (var park = mockStatic(MonsterPark.class);
                 var js = GraalJSScriptEngine.create()) {
                var cm = mock(NPCConversationManager.class);
                when(cm.getPlayer()).thenReturn(one);
                when(cm.getMapId()).thenReturn(951000000);
                park.when(() -> MonsterPark.availability(FIRST)).thenReturn("BOX");
                park.when(() -> MonsterPark.availability(SECOND)).thenReturn("READY");
                park.when(() -> MonsterPark.status(one, SECOND)).thenReturn("READY");
                var bindings = js.getBindings(ScriptContext.ENGINE_SCOPE);
                bindings.put("polyglot.js.allowHostAccess", true);
                bindings.put("polyglot.js.allowHostClassLookup", true);
                js.put("cm", cm);
                js.eval(Files.readString(Path.of(locale, "npc/9071004.js")));
                String prefix = locale.equals("scripts") ? "Advanced " : "高级线路 ";
                String first = prefix + "A (954050000)", second = prefix + "B (954060000)";
                js.eval("start(); action(1,4,0);");
                verify(cm).sendSimple(argThat(message -> !message.contains("#m")
                        && message.contains("#L0#" + first) && message.contains("#L1#" + second)
                        && message.contains("#L2#")));
                verify(cm).sendOk(contains(first));
                js.eval("start(); action(1,4,1); action(0,1,0);");
                verify(cm).sendYesNo(contains(second));
                park.verify(() -> MonsterPark.start(any(), anyInt()), never());
            }
        }
    }

    private void exerciseScripts() throws Exception {
        for (String locale : List.of("scripts","scripts-zh-CN")) {
            var scripts = new ArrayList<>(List.of("event/MonsterPark.js","portal/mPark_in00.js","portal/mPark_in01.js",
                    "portal/mPark_in02.js","portal/mPark_nextStage.js","portal/mPark_final.js",
                    "map/onUserEnter/mPark_stageEff.js","map/onFirstUserEnter/mpark_mobRegen.js",
                    "npc/9071004.js","npc/9071005.js"));
            for (int id = FIRST_BOX; id < FIRST_BOX + 7; ++id) scripts.add("item/consume_" + id + ".js");
            for (String file : scripts) {
                try (var js=GraalJSScriptEngine.create()) {
                    var bindings=js.getBindings(ScriptContext.ENGINE_SCOPE);
                    bindings.put("polyglot.js.allowHostAccess",true);
                    bindings.put("polyglot.js.allowHostClassLookup",true);
                    js.eval(Files.readString(Path.of(locale,file)));
                    if (file.startsWith("event/")) {
                        start();
                        js.put("fixture", event);
                        js.eval("scheduledTimeout(fixture)");
                        assertTrue(joined.isEmpty());
                        assertSame(lobby,two.getMap());
                    } else if (file.startsWith("portal/")) {
                        var pi = mock(PortalPlayerInteraction.class);
                        when(pi.getPlayer()).thenReturn(one);
                        js.put("pi",pi);
                        if (file.startsWith("portal/mPark_in")) {
                            String name = file.substring(file.indexOf("in0"),file.length()-3);
                            var in = gate(3,name,"mPark_"+name);
                            when(pi.getPortal()).thenReturn(in);
                            assertEquals(true,js.eval("enter(pi)"));
                            verify(pi).openNpc(9071004);
                            when(one.getLevel()).thenReturn(99);
                            assertEquals(false,js.eval("enter(pi)"));
                            verify(pi,times(1)).openNpc(9071004);
                            when(one.getLevel()).thenReturn(220);
                        } else {
                            assertEquals(false,js.eval("enter(pi)"));
                            verify(pi).playerMessage(eq(5),anyString());
                        }
                    } else if (file.startsWith("map/")) {
                        var ms = mock(MapScriptMethods.class);
                        when(ms.getPlayer()).thenReturn(one);
                        js.put("fixture",ms);
                        js.eval("start(fixture)");
                        if (file.startsWith("map/onUserEnter")) verify(ms).playerMessage(eq(5),anyString());
                    } else if (file.startsWith("item/")) {
                        var im = mock(NPCConversationManager.class);
                        when(im.getPlayer()).thenReturn(one);
                        js.put("im", im);
                        js.eval("start()");
                        verify(im).sendOk(anyString());
                        verify(im).dispose();
                        verify(one, never()).saveInventory(any());
                    } else {
                        var cm = mock(NPCConversationManager.class);
                        when(cm.getPlayer()).thenReturn(one);
                        when(cm.getMapId()).thenAnswer(a->one.getMapId());
                        js.put("cm",cm);
                        if (file.endsWith("9071004.js")) {
                            js.eval("start(); action(1,4,0);");
                            verify(cm).sendSimple(contains(locale.equals("scripts") ? "Closed" : "暂未开放"));
                            verify(cm).sendOk(contains(locale.equals("scripts") ? "gift boxes" : "礼盒"));
                            verify(cm,never()).sendYesNo(anyString());
                            js.eval("start(); action(1,4,2);");
                            verify(cm,times(2)).sendOk(anyString());
                        } else {
                            current.put(one,fields.get(0));
                            // A foreign instance must not grant a public exit.
                            js.eval("start(); action(1,1,0);");
                            verify(cm).sendYesNo(anyString());
                            assertSame(fields.get(0),one.getMap());
                            current.put(one,lobby);
                        }
                    }
                }
            }
            clearInvocations(event);
        }
    }
}
