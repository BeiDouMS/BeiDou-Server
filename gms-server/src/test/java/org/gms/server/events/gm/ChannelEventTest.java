package org.gms.server.events.gm;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.command.commands.gm0.JoinEventCommand;
import org.gms.client.command.commands.gm3.StartEventCommand;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.constants.id.MapId;
import org.gms.net.server.channel.Channel;
import org.gms.provider.Data;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.provider.wz.WZFiles;
import org.gms.server.TimerManager;
import org.gms.server.artisan.ArtisanBossMatch;
import org.gms.server.maps.MapleMap;
import org.gms.server.maps.Portal;
import org.gms.support.OfflineSkillContext;
import org.gms.util.I18nUtil;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedStatic;

import java.awt.Point;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class ChannelEventTest {
    private Channel channel;
    private final AtomicReference<Event> current = new AtomicReference<>();
    private MapleMap field;
    private MockedStatic<I18nUtil> strings;
    private MockedStatic<PacketCreator> packets;
    private MockedStatic<TimerManager> timers;
    private final List<Runnable> alarms = new ArrayList<>();

    @BeforeEach void setup() {
        strings = mockStatic(I18nUtil.class);
        packets = mockStatic(PacketCreator.class);
        timers = mockStatic(TimerManager.class);
        TimerManager manager = mock(TimerManager.class);
        timers.when(TimerManager::getInstance).thenReturn(manager);
        when(manager.schedule(any(), anyLong())).thenAnswer(a -> {
            alarms.add(a.getArgument(0));
            return mock(ScheduledFuture.class);
        });
        try (var server = mockStatic(org.gms.manager.ServerManager.class)) {
            var context = mock(org.springframework.context.ApplicationContext.class);
            when(context.getBean(org.gms.property.ServiceProperty.class)).thenReturn(new org.gms.property.ServiceProperty());
            server.when(org.gms.manager.ServerManager::getApplicationContext).thenReturn(context);
            channel = mock(Channel.class);
        }
        when(channel.getEvent()).thenAnswer(a -> current.get());
        doAnswer(a -> { current.set(a.getArgument(0)); return null; }).when(channel).setEvent(any());
        field = mock(MapleMap.class);
        when(field.getChannelServer()).thenReturn(channel);
        when(field.getId()).thenReturn(MapId.EVENT_COCONUT_HARVEST);
    }

    @AfterEach void cleanup() {
        if (timers != null) timers.close();
        if (packets != null) packets.close();
        if (strings != null) strings.close();
    }

    private class Player {
        final Character p = mock(Character.class);
        final Client c = mock(Client.class);
        int map = 104000000;
        int saved = -1;
        byte team = 5;
        Event active;
        boolean canWarp = true;
        final MapleMap home = mock(MapleMap.class);

        Player(int id) {
            when(p.getId()).thenReturn(id);
            when(p.getMapId()).thenAnswer(a -> map);
            when(p.isAlive()).thenReturn(true);
            when(p.isLoggedInWorld()).thenReturn(true);
            when(p.getMap()).thenAnswer(a -> map == field.getId() ? field : home);
            when(p.getClient()).thenReturn(c);
            when(c.getPlayer()).thenReturn(p);
            when(c.getChannelServer()).thenReturn(channel);
            when(p.channelActivity()).thenAnswer(a -> active);
            when(p.enterChannelActivity(any())).thenAnswer(a -> {
                if (active != null) return false;
                active = a.getArgument(0);
                return true;
            });
            doAnswer(a -> {
                if (active != null && active == a.getArgument(0)) {
                    Event last = active;
                    active = null;
                    last.release(id);
                }
                return null;
            }).when(p).exitChannelActivity(any());
            when(p.getTeam()).thenAnswer(a -> team);
            doAnswer(a -> { team = ((Integer) a.getArgument(0)).byteValue(); return null; }).when(p).setTeam(anyInt());
            doAnswer(a -> { saved = map; return null; }).when(p).saveLocation("EVENT");
            when(p.peekSavedLocation("EVENT")).thenAnswer(a -> saved);
            when(p.getSavedLocation("EVENT")).thenAnswer(a -> { int old = saved; saved = -1; return old; });
            doAnswer(a -> {
                if (canWarp) {
                    map = a.getArgument(0);
                    if (active != null && !active.includes(map)) p.exitChannelActivity(active);
                }
                return null;
            }).when(p).changeMap(anyInt());
            doAnswer(a -> { if (canWarp) map = ((MapleMap) a.getArgument(0)).getId(); return null; })
                    .when(p).changeMap(any(MapleMap.class), nullable(Portal.class));
        }

        void join() { ChannelEvents.join(c); }
    }

    private Player host(int mapId, int capacity) {
        when(field.getId()).thenReturn(mapId);
        Player gm = new Player(99);
        gm.map = mapId;
        new StartEventCommand().execute(gm.c, new String[]{String.valueOf(capacity)});
        return gm;
    }

    @Test void oneArgumentCapacityStatusFullCancellationAndNoReplacement() {
        Player gm = host(100000000, 1);
        Event round = current.get();
        assertEquals(1, round.capacity());
        new StartEventCommand().execute(gm.c, new String[]{"3"});
        assertSame(round, current.get());
        Player a = new Player(1), b = new Player(2);
        new JoinEventCommand().execute(a.c, new String[]{"status"});
        new JoinEventCommand().execute(a.c, new String[]{"typo"});
        assertNull(a.active);
        a.join();
        b.join();
        assertSame(round, a.active);
        assertNull(b.active);
        ChannelEvents.cancel(gm.c, false);
        assertNull(current.get());
        assertNull(a.active);
        assertEquals(104000000, a.map);
        assertEquals(-1, a.saved);
        assertEquals(-1, round.reserve(42));
        for (String invalid : List.of("0", "-5", "NaN", "999999999999")) {
            new StartEventCommand().execute(gm.c, new String[]{invalid});
            assertNull(current.get());
        }
    }

    @Test void matchPreAndPostChecksReleaseSeatWithoutSavingLocation() {
        host(100000000, 1);
        Player a = new Player(1);
        try (var match = mockStatic(ArtisanBossMatch.class)) {
            match.when(() -> ArtisanBossMatch.reserved(a.p)).thenReturn(true, false, true);
            a.join();
            a.join();
            assertNull(a.active);
            assertEquals(1, current.get().getLimit());
            verify(a.p, never()).saveLocation(anyString());
        }
    }

    @Test void returnFailureKeepsOriginAndCanRetryAfterEventClosed() {
        Player gm = host(100000000, 1);
        Player a = new Player(1);
        a.join();
        a.canWarp = false;
        ChannelEvents.cancel(gm.c, false);
        assertNotNull(a.active);
        assertEquals(104000000, a.saved);
        a.canWarp = true;
        ChannelEvents.leave(a.c);
        assertNull(a.active);
        assertEquals(104000000, a.map);
    }

    private static Data node(Object value) {
        Data node = mock(Data.class);
        when(node.getData()).thenReturn(value);
        return node;
    }

    private static Data coconutMap() {
        Data scene = mock(Data.class);
        Data group = mock(Data.class);
        Data fruit = mock(Data.class);
        when(scene.getChildByPath("1/obj")).thenReturn(group);
        when(group.getChildren()).thenReturn(List.of(fruit));
        doReturn(node("event")).when(fruit).getChildByPath("oS");
        doReturn(node("sandBeach")).when(fruit).getChildByPath("l0");
        doReturn(node("coconut")).when(fruit).getChildByPath("l1");
        doReturn(node(0)).when(fruit).getChildByPath("l2");
        doReturn(node("001")).when(fruit).getChildByPath("name");
        doReturn(node(-87)).when(fruit).getChildByPath("x");
        doReturn(node(-388)).when(fruit).getChildByPath("y");
        return scene;
    }

    @Test void teamRebalanceCancellationAndStaleTimersCannotTouchReplacement() {
        Player gm = host(MapId.EVENT_COCONUT_HARVEST, 2);
        Player a = new Player(1), b = new Player(2), replacement = new Player(3);
        a.join();
        b.join();
        ChannelEvents.leave(a.c);
        assertEquals(5, a.team);
        replacement.join();
        assertNotEquals(b.team, replacement.team);
        AtomicReference<Coconut> coconuts = new AtomicReference<>();
        doAnswer(i -> { coconuts.set(i.getArgument(0)); return null; }).when(field).setCoconut(any());
        when(field.getCoconut()).thenAnswer(i -> coconuts.get());
        try (var providers = mockStatic(DataProviderFactory.class)) {
            var provider = mock(DataProvider.class);
            providers.when(() -> DataProviderFactory.getDataProvider(WZFiles.MAP)).thenReturn(provider);
            doReturn(coconutMap()).when(provider).getData("Map/Map1/109080000.img");
            ChannelEvents.play(gm.c);
        }
        assertEquals(1, alarms.size());
        Coconut before = coconuts.get();
        long now = System.currentTimeMillis() + 6000;
        when(b.p.getPosition()).thenReturn(new Point(500, 500));
        before.hit(b.p, 506, now);
        before.hit(gm.p, 1, now);
        before.hit(b.p, 1, now);
        assertEquals(0, before.getCoconut(1).getHits());
        when(b.p.getPosition()).thenReturn(new Point(-87, -330));
        before.hit(b.p, 1, now - 6000);
        assertEquals(0, before.getCoconut(1).getHits());
        before.hit(b.p, 1, now);
        before.hit(b.p, 1, now + 999);
        assertEquals(1, before.getCoconut(1).getHits());
        before.hit(b.p, 1, now + 1000);
        assertEquals(2, before.getCoconut(1).getHits());
        ChannelEvents.cancel(gm.c, true);
        assertNull(coconuts.get());
        assertEquals(5, b.team);
        ChannelEvents.open(gm.c, 2);
        Event newEvent = current.get();
        alarms.get(0).run();
        assertSame(newEvent, current.get());
        assertEquals(1, alarms.size());
    }

    @Test void bothSnowballTeamsPlayButOnlyActualWinnerCanCollectOnce() {
        Player gm = host(MapId.EVENT_SNOWBALL, 2);
        Snowball[] balls = new Snowball[2];
        when(field.getSnowball(anyInt())).thenAnswer(i -> balls[(int) i.getArgument(0)]);
        doAnswer(i -> { balls[(int) i.getArgument(0)] = i.getArgument(1); return null; })
                .when(field).setSnowball(anyInt(), any());
        Player a = new Player(1), b = new Player(2);
        a.join();
        ChannelEvents.play(gm.c);
        assertEquals(Event.Phase.OPEN, current.get().phase());
        b.join();
        ChannelEvents.play(gm.c);
        assertTrue(balls[0].isHittable() && balls[1].isHittable());
        packets.verify(() -> PacketCreator.showForcedEquip(0));
        packets.verify(() -> PacketCreator.showForcedEquip(1));
        when(b.p.getPosition()).thenReturn(new Point(400, 155));
        for (int i = 1; i <= 3; i++) balls[1].hit(b.p, 1, 1000L * i);
        assertEquals(0, balls[1].getPosition());
        when(b.p.getPosition()).thenReturn(new Point(400, -84));
        for (int i = 1; i <= 3; i++) balls[1].hit(b.p, 1, 1000L * i);
        assertEquals(1, balls[1].getPosition());
        assertEquals(0, balls[0].getPosition());
        balls[1].hit(b.p, 3, 4000);
        assertEquals(7500, balls[0].getSnowmanHP());
        when(b.p.getPosition()).thenReturn(new Point(-440, -84));
        balls[1].hit(b.p, 3, 5000);
        assertTrue(balls[0].getSnowmanHP() < 7500);
        alarms.get(0).run();
        alarms.get(1).run();
        assertNull(balls[0]);
        assertNull(balls[1]);
        assertEquals(104000000, a.map);
        assertEquals(MapId.EVENT_WINNER, b.map);
        assertNull(current.get());
        try (var items = mockStatic(InventoryManipulator.class)) {
            items.when(() -> InventoryManipulator.addDefaultGrant(b.c, 4031019, (short) 1)).thenReturn(false, true);
            ChannelEvents.claim(a.c);
            ChannelEvents.claim(b.c);
            assertTrue(b.active.won(2));
            b.canWarp = false;
            ChannelEvents.claim(b.c);
            ChannelEvents.claim(b.c);
            items.verify(() -> InventoryManipulator.addDefaultGrant(b.c, 4031019, (short) 1), times(2));
            items.verifyNoMoreInteractions();
            b.canWarp = true;
            ChannelEvents.leave(b.c);
            assertEquals(104000000, b.map);
            assertEquals(5, b.team);
        }
    }

    @Test void snowballFollowsFlagsAndStopsAtFinishLine() {
        assertEquals(400, Snowball.ballX(0));
        assertEquals(610, Snowball.ballX(45));
        assertEquals(1350, Snowball.ballX(290));
        assertEquals(2430, Snowball.ballX(560));
        assertEquals(3425, Snowball.ballX(900));
        assertEquals(3425, Snowball.ballX(999));
        for (int i = 1; i <= 900; i++) assertTrue(Snowball.ballX(i) > Snowball.ballX(i - 1));
    }

    @Test void snowballWireReservesZeroForANonworkingSnowman() {
        var a = mock(Snowball.class);
        var b = mock(Snowball.class);
        when(a.getSnowmanHP()).thenReturn(0, 1, 75);
        when(b.getSnowmanHP()).thenReturn(74, 76, 7500);
        packets.when(() -> PacketCreator.rollSnowBall(false, 1, a, b)).thenCallRealMethod();
        for (int[] expected : List.of(new int[]{0, 1}, new int[]{1, 2}, new int[]{1, 100})) {
            var data = java.nio.ByteBuffer.wrap(PacketCreator.rollSnowBall(false, 1, a, b).getBytes())
                    .order(java.nio.ByteOrder.LITTLE_ENDIAN);
            assertEquals(0x119, data.getShort());
            assertEquals(15, data.remaining());
            assertEquals(1, data.get());
            assertEquals(expected[0], data.getInt());
            assertEquals(expected[1], data.getInt());
        }
    }

    @Test void quizExcludesSpectatorsAndWrongAnswerAndRunsSettlementOnce() {
        host(MapId.EVENT_OX_QUIZ, 2);
        Player a = new Player(1), b = new Player(2), observer = new Player(3);
        a.join();
        b.join();
        when(a.p.getPosition()).thenReturn(new Point(15, 100));
        when(b.p.getPosition()).thenReturn(new Point(-600, 100));
        Event round = current.get();
        assertTrue(round.begin(channel, field));
        OxQuiz quiz = new OxQuiz(field, List.of(new OxQuiz.Question(1, 1, 0, "题干", "说明")));
        strings.when(() -> I18nUtil.getMessage("ChannelEvent.question", "题干")).thenReturn("[OX] 题干");
        strings.when(() -> I18nUtil.getMessage("ChannelEvent.right", "说明")).thenReturn("[OX] 说明");
        when(field.getOx()).thenReturn(quiz);
        quiz.sendQuestion();
        packets.verify(() -> PacketCreator.serverNotice(6, "[OX] 题干"));
        packets.verify(() -> PacketCreator.serverNotice(6, "[OX] 说明"), never());
        alarms.get(0).run();
        alarms.get(0).run();
        packets.verify(() -> PacketCreator.serverNotice(6, "[OX] 说明"));
        verify(a.p).gainExp(200, true, true);
        verify(b.p, never()).gainExp(200, true, true);
        verify(observer.p, never()).gainExp(200, true, true);
        assertEquals(MapId.EVENT_WINNER, a.map);
        assertEquals(104000000, b.map);
        assertTrue(round.won(1));
        assertFalse(round.won(2));
    }

    @Test void raceNeedsFinalStageAndNonParticipantCannotUsePrizePortal() {
        host(MapId.EVENT_PHYSICAL_FITNESS, 1);
        Player a = new Player(1);
        Portal gate = mock(Portal.class);
        when(gate.getTargetMapId()).thenReturn(MapId.EVENT_WINNER);
        assertTrue(ChannelEvents.courseFinish(a.c, gate));
        assertEquals(104000000, a.map);
        a.join();
        Event round = current.get();
        assertTrue(round.begin(channel, field));
        ChannelEvents.courseFinish(a.c, gate);
        assertEquals(MapId.EVENT_PHYSICAL_FITNESS, a.map);
        a.map = MapId.FITNESS_EVENT_LAST;
        ChannelEvents.courseFinish(a.c, gate);
        assertEquals(MapId.EVENT_WINNER, a.map);
        assertTrue(round.won(1));
        ChannelEvents.leave(a.c, true);
        assertEquals(104000000, a.map);
        assertFalse(round.won(1));
    }

    @Test void realQuizNodeNamesCanBeSparseWithoutInventingAnswers() {
        var quiz = mock(org.gms.provider.Data.class);
        var group = mock(org.gms.provider.Data.class);
        var last = mock(org.gms.provider.Data.class);
        var answer = mock(org.gms.provider.Data.class);
        var prompt = mock(org.gms.provider.Data.class);
        var missing = mock(org.gms.provider.Data.class);
        when(quiz.getChildren()).thenReturn(List.of(group));
        when(group.getName()).thenReturn("9");
        when(group.getChildren()).thenReturn(List.of(missing, last));
        when(missing.getName()).thenReturn("2");
        when(last.getName()).thenReturn("50");
        when(last.getChildByPath("a")).thenReturn(answer);
        when(answer.getData()).thenReturn(0);
        assertThrows(IllegalStateException.class, () -> OxQuiz.chooseSet(quiz));
        when(last.getChildByPath("q")).thenReturn(prompt);
        when(prompt.getData()).thenReturn("text\r\nquiz");
        assertEquals(List.of(new OxQuiz.Question(9, 50, 0, "text quiz", "")), OxQuiz.chooseSet(quiz));
        when(answer.getData()).thenReturn(7);
        assertThrows(IllegalStateException.class, () -> OxQuiz.chooseSet(quiz));
    }

    @Test void failedStartReturnsEveryoneAndResetsMapForAnotherAttempt() {
        Player gm = host(MapId.EVENT_PHYSICAL_FITNESS, 1), entrant = new Player(1);
        entrant.join();
        ChannelEvents.play(gm.c);
        verify(field).setEventStarted(false);
        assertNull(entrant.active);
        assertNull(current.get());
        assertEquals(104000000, entrant.map);
        ChannelEvents.open(gm.c, 5);
        assertTrue(current.get().reserve(7) >= 0);
    }

    @Test void registrationCancelledWhileLoadingDoesNotLeakASeat() {
        Player gm = host(101000000, 1), entrant = new Player(1);
        Event round = current.get();
        doAnswer(a -> {
            ChannelEvents.cancel(gm.c, false);
            entrant.map = 101000000;
            return null;
        }).when(entrant.p).changeMap(101000000);
        entrant.join();
        assertNull(entrant.active);
        assertNull(current.get());
        assertEquals(104000000, entrant.map);
        assertFalse(round.contains(1));
    }

    public static class Dialog {
        public Client client;
        public Portal portal;
        public Client getClient() { return client; }
        public Portal getPortal() { return portal; }
        public int getNpc() { return 9000011; }
        public void sendNext(String text) {}
        public void sendNextPrev(String text) {}
        public void sendSimple(String text) {}
        public void sendYesNo(String text) {}
        public void dispose() {}
    }

    @Test void bilingualNpcAndPortalScriptsUseRealAdmissionAndNoRewardForSpectator() throws Exception {
        host(101000000, 1);
        for (String folder : List.of("scripts", "scripts-zh-CN")) {
            Player a = new Player(1);
            Dialog dialog = new Dialog();
            dialog.client = a.c;
            dialog.portal = mock(Portal.class);
            try (var js = com.oracle.truffle.js.scriptengine.GraalJSScriptEngine.create()) {
                var bindings = js.getBindings(javax.script.ScriptContext.ENGINE_SCOPE);
                bindings.put("polyglot.js.allowHostAccess", true);
                bindings.put("polyglot.js.allowHostClassLookup", true);
                bindings.put("cm", dialog);
                bindings.put("pi", dialog);
                for (int npc : List.of(9000001, 9000011)) {
                    js.eval(java.nio.file.Files.readString(java.nio.file.Path.of(folder, "npc", npc + ".js")));
                    String open = npc == 9000001 ? "start();action(1,0,0);action(1,0,0);" : "start();action(1,0,0);";
                    js.eval(open + "action(1,4,0)");
                    assertNull(a.active);
                    js.eval("status=0;" + open + "action(1,4,2)");
                    assertSame(current.get(), a.active);
                    js.eval(java.nio.file.Files.readString(java.nio.file.Path.of(folder, "npc/9000012.js")));
                    js.eval("start();action(1,4,0);action(0,1,0)");
                    assertSame(current.get(), a.active);
                    js.eval("start();action(1,4,0);action(1,1,0)");
                    assertNull(a.active);
                }
                a.map = MapId.EVENT_WINNER;
                a.saved = 123456789;
                js.eval(java.nio.file.Files.readString(java.nio.file.Path.of(folder, "npc/9000002.js")));
                js.eval("start();action(1,0,0);action(1,0,0);action(1,0,0);");
                assertEquals(MapId.EVENT_WINNER, a.map);
                verify(a.p, never()).haveItem(4031019);
                js.eval(java.nio.file.Files.readString(java.nio.file.Path.of(folder, "npc/9000010.js")));
                js.eval("start(); action(1,0,0);");
                assertEquals(MapId.LITH_HARBOUR, a.map);
                js.eval(java.nio.file.Files.readString(java.nio.file.Path.of(folder, "portal/rand_ola.js")));
                assertEquals(false, js.eval("enter(pi)"));
            }
        }
    }

    @Test void returnUsesCapturedOriginInsteadOfLaterUnrelatedSavedLocation() {
        host(101000000, 1);
        Player a = new Player(1);
        a.join();
        a.saved = 999000000;
        ChannelEvents.leave(a.c);
        assertEquals(104000000, a.map);
        assertEquals(999000000, a.saved);
        assertNull(a.active);
    }

    @Test void olasRandomDoorAndAllFourStaticVariantsHaveARealFinish() {
        for (int first : List.of(109030001, 109030101, 109030201, 109030301, 109030401)) {
            Player gm = host(first, 1);
            Player a = new Player(1);
            a.join();
            Event round = current.get();
            assertTrue(round.begin(channel, field));
            a.map = first + 2;
            Portal portal = mock(Portal.class);
            if (first == 109030001) {
                when(portal.getScriptName()).thenReturn("rand_ola");
                when(portal.getName()).thenReturn("ch" + (round.olaDoor(2) < 10 ? "0" : "") + round.olaDoor(2));
                assertTrue(ChannelEvents.olaPortal(a.c, portal));
            } else {
                when(portal.getTargetMapId()).thenReturn(MapId.EVENT_WINNER);
                assertTrue(ChannelEvents.courseFinish(a.c, portal));
            }
            assertTrue(round.won(1));
            assertNull(current.get());
            ChannelEvents.leave(a.c, true);
            assertNull(a.active);
        }
    }

    @Test void hostEndsTreasureHuntFromSideRoomWithoutMintingAReward() {
        Player gm = host(MapId.EVENT_FIND_THE_JEWEL, 2);
        Portal gate = mock(Portal.class);
        when(field.getPortal("join00")).thenReturn(gate);
        Player player = new Player(1);
        player.join();
        Event event = current.get();
        ChannelEvents.play(gm.c);
        verify(gate).setPortalStatus(true);
        player.map = 109010203;
        assertTrue(event.includes(player.map));
        assertFalse(event.includes(MapId.EVENT_OX_QUIZ));
        ChannelEvents.cancel(gm.c, true);
        verify(gate).setPortalStatus(false);
        assertEquals(104000000, player.map);
        assertNull(player.active);
        assertFalse(event.won(1));
    }
}
