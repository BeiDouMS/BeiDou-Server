package org.gms.server.artisan;

import com.oracle.truffle.js.scriptengine.GraalJSScriptEngine;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.manager.ServerManager;
import org.gms.net.server.PlayerStorage;
import org.gms.net.server.channel.Channel;
import org.gms.net.server.world.Party;
import org.gms.net.server.world.PartyCharacter;
import org.gms.net.server.world.World;
import org.gms.property.ServiceProperty;
import org.gms.server.TimerManager;
import org.gms.server.artisan.ArtisanBossHall.Route;
import org.gms.server.events.gm.Event;
import org.gms.server.expeditions.Expedition;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineSkillContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.context.ApplicationContext;

import javax.script.ScriptContext;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class ArtisanBossMatchTest {
    private static final String CODE = "BALROG_NORMAL";
    private static final String[] TEXT = {"paired", "ended", "joined", "other confirmed"};
    private final AtomicLong clock = new AtomicLong(1000);
    private final ArtisanBossMatch queue = new ArtisanBossMatch(clock::get);
    private Channel channel;
    private World world;
    private Character host, guest;
    private MockedStatic<ArtisanBossHall> hall;

    @BeforeEach void before() {
        world = mock(World.class);
        try (var manager = mockStatic(ServerManager.class)) {
            var context = mock(ApplicationContext.class);
            when(context.getBean(ServiceProperty.class)).thenReturn(new ServiceProperty());
            manager.when(ServerManager::getApplicationContext).thenReturn(context);
            channel = makeChannel();
        }
        host = player(channel, 1);
        guest = player(channel, 2);
        hall = entrance();
    }

    private static MockedStatic<ArtisanBossHall> entrance() {
        var hall = mockStatic(ArtisanBossHall.class);
        hall.when(() -> ArtisanBossHall.destination(any(), anyString())).thenReturn(105100100);
        return hall;
    }

    @AfterEach void after() {
        if (hall != null) hall.close();
    }

    private Channel makeChannel() {
        var ch = mock(Channel.class);
        var storage = mock(PlayerStorage.class);
        when(ch.getPlayerStorage()).thenReturn(storage);
        return ch;
    }

    private Character player(Channel ch, int id) {
        var p = mock(Character.class);
        var c = mock(Client.class);
        var map = mock(MapleMap.class);
        when(p.getClient()).thenReturn(c);
        when(p.getWorldServer()).thenReturn(world);
        when(c.getPlayer()).thenReturn(p);
        when(c.getChannelServer()).thenReturn(ch);
        when(c.isSessionActive()).thenReturn(true);
        when(ch.getPlayerStorage().getCharacterById(id)).thenReturn(p);
        when(p.getId()).thenReturn(id);
        when(p.getAccountId()).thenReturn(10 + id);
        when(p.getName()).thenReturn("QA" + id);
        when(p.getLevel()).thenReturn(150);
        when(p.isLoggedInWorld()).thenReturn(true);
        when(p.isAlive()).thenReturn(true);
        when(p.getMap()).thenReturn(map);
        when(p.getMapId()).thenReturn(910001000);
        return p;
    }

    private int ticket(Character p) { return Integer.parseInt(queue.view(p)[2]); }
    private String post(Character p) { return queue.enter(p, CODE, "POST", 0, TEXT); }
    private String apply(Character p, int id) { return queue.enter(p, CODE, "JOIN", id, TEXT); }

    private int pair() {
        assertEquals("WAITING", post(host));
        assertEquals("PAIRED", apply(guest, ticket(host)));
        return ticket(host);
    }

    private void attach(Party party, Character p) {
        var slot = mock(PartyCharacter.class);
        doReturn(p.getId()).when(slot).getId();
        when(slot.isOnline()).thenReturn(true);
        when(slot.getPlayer()).thenReturn(p);
        when(p.getParty()).thenReturn(party);
        when(party.getMemberById(p.getId())).thenReturn(slot);
        party.getMembers().add(slot);
    }

    private Party party(Character leader) {
        var party = mock(Party.class);
        when(party.getId()).thenReturn(77);
        doReturn(leader.getId()).when(party).getLeaderId();
        when(party.getMembers()).thenReturn(new ArrayList<>());
        when(world.getParty(77)).thenReturn(party);
        attach(party, leader);
        return party;
    }

    @Test void doubleConsentFormsNativePartyWithoutPaymentOrTravelAndIgnoresReplays() {
        int id = pair();
        assertEquals("PAIR", queue.view(host)[0]);
        assertEquals("PAIR", queue.view(guest)[0]);
        assertEquals(id, ticket(guest));
        try (var nativeParty = mockStatic(Party.class)) {
            nativeParty.when(() -> Party.createParty(host, true)).thenAnswer(i -> {
                party(host);
                return true;
            });
            nativeParty.when(() -> Party.joinParty(guest, 77, true)).thenAnswer(i -> {
                attach(host.getParty(), guest);
                return true;
            });
            assertEquals("CONFIRMED", queue.accept(guest, id));
            assertEquals("CONFIRMED", queue.accept(guest, id));
            assertEquals("ACCEPTED", queue.view(guest)[0]);
            assertEquals("1", queue.view(host)[9]);
            nativeParty.verifyNoInteractions();
            assertEquals("JOINED", queue.accept(host, id));
            assertEquals("STALE", queue.accept(host, id));
            nativeParty.verify(() -> Party.createParty(host, true), times(1));
            nativeParty.verify(() -> Party.joinParty(guest, 77, true), times(1));
            assertSame(host.getParty(), guest.getParty());
            assertEquals(2, host.getParty().getMembers().size());
            assertFalse(queue.held(host.getAccountId()));
            assertFalse(queue.held(guest.getAccountId()));
            verify(host).dropMessage(5, "joined");
            verify(guest).dropMessage(5, "joined");
            verify(host, never()).changeMap(anyInt());
            verify(guest, never()).changeMap(anyInt());
            verify(host, never()).gainMeso(anyInt(), anyBoolean());
        }
    }

    @Test void nativeJoinRefusalNeverDisbandsAPublishedParty() {
        int id = pair();
        try (var nativeParty = mockStatic(Party.class)) {
            nativeParty.when(() -> Party.createParty(host, true)).thenAnswer(i -> {
                party(host);
                return true;
            });
            queue.accept(host, id);
            assertEquals("CHANGED", queue.accept(guest, id));
            assertNotNull(host.getParty());
            nativeParty.verify(() -> Party.leaveParty(any(), any()), never());
            assertEquals(0, queue.view(guest).length);
        }
    }

    @Test void automaticApplicantMayWaitForLeaderItemInEitherOrder() {
        for (var route : List.of(Route.SCARGA, Route.LATANICA)) {
            int item = route == Route.SCARGA ? 4032246 : 4000381;
            String code = route.name();
            when(host.haveItem(item)).thenReturn(true);
            assertEquals("GATE", queue.enter(guest, code, "POST", 0, TEXT));
            assertEquals("WAITING", queue.enter(guest, code, "AUTO", 0, TEXT));
            assertEquals("APPLY", queue.view(guest)[0]);
            assertEquals(0, queue.board(host, code).length);
            assertEquals("STALE", queue.enter(host, code, "JOIN", ticket(guest), TEXT));
            assertEquals("PAIRED", queue.enter(host, code, "AUTO", 0, TEXT));
            assertEquals(host.getName(), queue.view(guest)[4]);
            queue.withdraw(host, ticket(host));
            assertEquals("WAITING", queue.enter(host, code, "POST", 0, TEXT));
            assertEquals("PAIRED", queue.enter(guest, code, "AUTO", 0, TEXT));
            assertEquals(host.getName(), queue.view(guest)[4]);
            int id = ticket(host);
            queue.accept(guest, id);
            when(host.haveItem(item)).thenReturn(false);
            assertEquals("GATE", queue.accept(host, id));
        }
    }

    @Test void nativeNotificationFailureKeepsPartyAndClearsBothReservations() {
        int id = pair();
        try (var nativeParty = mockStatic(Party.class)) {
            nativeParty.when(() -> Party.createParty(host, true)).thenAnswer(i -> {
                party(host);
                throw new IllegalStateException("create notice");
            });
            queue.accept(host, id);
            assertEquals("CHANGED", queue.accept(guest, id));
            assertFalse(queue.held(11));
            assertFalse(queue.held(12));
            id = pair();
            nativeParty.when(() -> Party.joinParty(guest, 77, true)).thenAnswer(i -> {
                throw new IllegalStateException("party removed before joining");
            });
            queue.accept(host, id);
            assertEquals("CHANGED", queue.accept(guest, id));
            verify(guest.getMap()).removePartyMember(guest, 77);
            id = pair();
            nativeParty.when(() -> Party.joinParty(guest, 77, true)).thenAnswer(i -> {
                attach(host.getParty(), guest);
                throw new IllegalStateException("join notice");
            });
            queue.accept(host, id);
            assertEquals("JOINED", queue.accept(guest, id));
            nativeParty.verify(() -> Party.leaveParty(any(), any()), never());
            assertFalse(queue.held(11));
            assertFalse(queue.held(12));
        }
    }

    @Test void channelTargetAccountAndOldRequestAreIsolated() {
        Character remote = player(makeChannel(), 3);
        Character duplicate = player(channel, 4);
        doReturn(host.getAccountId()).when(duplicate).getAccountId();
        assertEquals("WAITING", post(host));
        int first = ticket(host);
        assertEquals("BUSY", post(host));
        assertEquals("BUSY", post(duplicate));
        assertEquals(0, queue.board(remote, CODE).length);
        assertEquals("STALE", apply(remote, first));
        assertEquals("STALE", queue.enter(guest, "BALROG_EASY", "JOIN", first, TEXT));
        assertEquals("INVALID", queue.enter(guest, "UNKNOWN", "AUTO", 0, TEXT));
        assertEquals(1, queue.board(guest, CODE).length);
        assertEquals("PAIRED", apply(guest, first));
        assertEquals("STALE", queue.accept(host, first));
        assertEquals("STALE", queue.withdraw(remote, ticket(host)));
        assertEquals("CANCELLED", queue.withdraw(guest, ticket(host)));
        assertEquals(0, queue.view(host).length);
        assertEquals("WAITING", post(host));
        assertEquals("STALE", apply(guest, first));
    }

    @Test void automaticMatchingUsesOldestCompatibleAdvertAndNeverCombinesTwoParties() {
        assertEquals("WAITING", queue.enter(host, CODE, "AUTO", 0, TEXT));
        assertEquals("PAIRED", queue.enter(guest, CODE, "AUTO", 0, TEXT));
        assertEquals(host.getName(), queue.view(guest)[4]);
        queue.withdraw(host, ticket(host));
        var old = party(host);
        var ally = player(channel, 4);
        attach(old, ally);
        assertEquals("WAITING", queue.enter(host, CODE, "AUTO", 0, TEXT));
        assertTrue(queue.held(ally.getAccountId()));
        assertEquals("BUSY", post(ally));
        assertEquals("WAITING", post(guest));
        var third = player(channel, 3);
        assertEquals("PAIRED", queue.enter(third, CODE, "AUTO", 0, TEXT));
        assertEquals("2", queue.view(third)[6]);
        assertEquals(host.getName(), queue.view(third)[4]);
        assertEquals("POST", queue.view(guest)[0]);
        attach(old, player(channel, 5));
        queue.sweep();
        assertFalse(queue.held(ally.getAccountId()));
        assertEquals(0, queue.view(third).length);
        assertEquals("POST", queue.view(guest)[0]);
    }

    @Test void existingLeaderCanFillSixthSlotAndNeverCreatesAnotherParty() {
        var old = party(host);
        for (int i = 3; i <= 6; i++) attach(old, player(channel, i));
        int id = pair();
        try (var nativeParty = mockStatic(Party.class)) {
            nativeParty.when(() -> Party.joinParty(guest, 77, true)).thenAnswer(i -> {
                attach(old, guest);
                return true;
            });
            queue.accept(host, id);
            assertEquals("JOINED", queue.accept(guest, id));
            nativeParty.verify(() -> Party.createParty(host, true), never());
            assertEquals(6, old.getMembers().size());
            assertEquals("GATE", post(host));
        }
    }

    @Test void timeoutOnEitherStageClearsBothAndCannotBeExtendedByRefresh() {
        post(host);
        clock.addAndGet(179_999);
        assertEquals("1", queue.view(host)[3]);
        clock.incrementAndGet();
        queue.sweep();
        assertFalse(queue.held(host.getAccountId()));
        int id = pair();
        queue.accept(guest, id);
        clock.addAndGet(30_000);
        assertEquals("STALE", queue.accept(host, id));
        assertFalse(queue.held(host.getAccountId()));
        assertFalse(queue.held(guest.getAccountId()));
    }

    @Test void disconnectReplacedSessionTravelAndPartyChangesCancelPendingMatches() {
        int id = pair();
        when(guest.getClient().isSessionActive()).thenReturn(false);
        when(guest.getAccountId()).thenReturn(0);
        queue.sweep();
        assertFalse(queue.held(12));
        assertEquals("STALE", queue.accept(host, id));
        guest = player(channel, 2);
        pair();
        guest = player(channel, 2);
        assertEquals(0, queue.view(host).length);
        pair();
        when(host.getMapId()).thenReturn(100000000);
        assertEquals(0, queue.view(guest).length);
        when(host.getMapId()).thenReturn(910001000);
        pair();
        party(guest);
        queue.sweep();
        assertEquals(0, queue.view(host).length);
    }

    @Test void activitySeatExpeditionAndGateChangeAllPreventCommit() {
        int id = pair();
        queue.accept(host, id);
        var event = mock(Event.class);
        when(channel.getEvent()).thenReturn(event);
        when(event.contains(2)).thenReturn(true);
        assertEquals("STALE", queue.accept(guest, id));
        when(event.contains(2)).thenReturn(false);
        when(guest.channelActivity()).thenReturn(event);
        assertEquals("BUSY", post(guest));
        when(guest.channelActivity()).thenReturn(null);
        var expedition = mock(Expedition.class);
        when(channel.getExpeditions()).thenReturn(List.of(expedition));
        when(expedition.contains(guest)).thenReturn(true);
        assertEquals("BUSY", post(guest));
        when(expedition.contains(guest)).thenReturn(false);
        id = pair();
        queue.accept(host, id);
        hall.when(() -> ArtisanBossHall.destination(guest, CODE)).thenReturn(0);
        assertEquals("GATE", queue.accept(guest, id));
        assertNull(host.getParty());
        assertFalse(queue.held(host.getAccountId()));
    }

    @Test void originalEntranceItemsAndStoryBranchesAreCheckedWithoutConsuming() {
        assertFalse(ArtisanBossMatch.gate(host, Route.ZAKUM, true));
        when(host.getQuestStatus(100200)).thenReturn((byte) 1);
        when(host.getQuestStatus(100201)).thenReturn((byte) 2);
        when(host.haveItem(4001017)).thenReturn(true);
        assertTrue(ArtisanBossMatch.gate(host, Route.ZAKUM, true));
        assertFalse(ArtisanBossMatch.gate(host, Route.HORNTAIL, true));
        when(host.haveItem(4001086)).thenReturn(true);
        assertTrue(ArtisanBossMatch.gate(host, Route.HORNTAIL, true));
        assertFalse(ArtisanBossMatch.gate(host, Route.SCARGA, true));
        assertTrue(ArtisanBossMatch.gate(host, Route.SCARGA, false));
        when(host.getQuestStatus(30011)).thenReturn((byte) 1);
        assertFalse(ArtisanBossMatch.gate(host, Route.CQ, false));
        when(host.getQuestStatus(6361)).thenReturn((byte) 2);
        assertFalse(ArtisanBossMatch.gate(host, Route.PAPULATUS, true));
    }

    @Test void twoConcurrentApplicantsCannotTakeTheSameVacancy() throws Exception {
        assertEquals("WAITING", post(host));
        var other = player(channel, 3);
        int id = ticket(host);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var calls = List.of(guest, other).stream().map(p -> pool.submit(() -> {
                try (var ignored = entrance()) {
                    start.await(4, TimeUnit.SECONDS);
                    return apply(p, id);
                }
            })).toList();
            start.countDown();
            assertEquals(Set.of("PAIRED", "STALE"), Set.of(calls.get(0).get(5, TimeUnit.SECONDS),
                    calls.get(1).get(5, TimeUnit.SECONDS)));
            assertNotEquals(queue.held(guest.getAccountId()), queue.held(other.getAccountId()));
        }
    }

    @Test void publicActivityInterlockAndExplicitLeaveRequireTheSameParty() {
        try (var manager = mockStatic(TimerManager.class)) {
            var timer = mock(TimerManager.class);
            manager.when(TimerManager::getInstance).thenReturn(timer);
            assertEquals("WAITING", ArtisanBossMatch.request(host, CODE, "POST", 0, TEXT));
            assertTrue(ArtisanBossMatch.reserved(host));
            assertFalse(ArtisanBossMatch.leave(host, 77));
            int id = Integer.parseInt(ArtisanBossMatch.status(host)[2]);
            assertEquals("CANCELLED", ArtisanBossMatch.cancel(host, id));
            assertFalse(ArtisanBossMatch.reserved(host));
            party(host);
            assertFalse(ArtisanBossMatch.leave(host, 75));
            when(host.leaveParty()).thenReturn(true);
            assertTrue(ArtisanBossMatch.leave(host, 77));
            verify(host, times(1)).leaveParty();
            finishSweep(timer);
        }
    }

    private static void finishSweep(TimerManager timer) {
        var task = ArgumentCaptor.forClass(Runnable.class);
        verify(timer).schedule(task.capture(), eq(2_000L));
        task.getValue().run();
    }

    public static class Dialogue {
        Character actor;
        String text;
        public Character getPlayer() { return actor; }
        public void sendSimple(String s) { text = s; }
        public void sendOk(String s) { text = s; }
        public void dispose() {}
    }

    @Test void nativeGraalDialogsExchangeServerTicketsAcrossLocales() throws Exception {
        hall.when(() -> ArtisanBossHall.inspect(any(), eq(CODE))).thenReturn(new int[]{50, 6, 30, 2, 2, 1, 0, 0, 0});
        try (var manager = mockStatic(TimerManager.class);
             var zh = GraalJSScriptEngine.create(); var en = GraalJSScriptEngine.create()) {
            var timer = mock(TimerManager.class);
            manager.when(TimerManager::getInstance).thenReturn(timer);
            Dialogue leader = new Dialogue(), applicant = new Dialogue();
            leader.actor = host;
            applicant.actor = guest;
            for (var js : List.of(zh, en)) {
                var bindings = js.getBindings(ScriptContext.ENGINE_SCOPE);
                bindings.put("polyglot.js.allowHostAccess", true);
                bindings.put("polyglot.js.allowHostClassLookup", true);
                bindings.put("cm", js == zh ? leader : applicant);
                js.eval(Files.readString(Path.of(js == zh ? "scripts-zh-CN" : "scripts", "npc/9031006.js")));
            }
            String open = "start(); action(1,4,10); action(1,4,100); action(1,4,45);";
            zh.eval(open + "action(1,4,50)");
            assertTrue(leader.text.contains("#L54#"), leader.text);
            en.eval(open);
            assertTrue(applicant.text.contains("#L200#"), applicant.text);
            en.eval("action(1,4,200); action(1,4,53)");
            assertTrue(ArtisanBossMatch.reserved(guest), applicant.text);
            zh.eval("action(1,4,52)");
            assertTrue(leader.text.contains("对方已确认"), leader.text);
            zh.eval("action(1,4,54)");
            assertFalse(ArtisanBossMatch.reserved(guest));
            assertFalse(ArtisanBossMatch.reserved(host));
            finishSweep(timer);
        }
    }
}
