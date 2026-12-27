package org.gms.server.maps;

import com.oracle.truffle.js.scriptengine.GraalJSScriptEngine;
import org.gms.client.Character;
import org.gms.manager.ServerManager;
import org.junit.jupiter.api.BeforeAll;
import org.springframework.context.ApplicationContext;
import org.gms.dao.BorrowedMapper;
import org.gms.server.life.SpawnPoint;
import org.gms.util.DatabaseConnection;
import java.sql.Connection;
import java.util.List;
import org.gms.scripting.event.EventInstanceManager;
import org.gms.scripting.event.EventManager;
import org.gms.scripting.npc.NPCConversationManager;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterInformationProvider;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import javax.script.ScriptContext;
import java.awt.Point;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class NightMarketTrialTest {
    @BeforeAll static void scriptContext() throws Exception {
        try (var manager = mockStatic(ServerManager.class)) {
            var context = mock(ApplicationContext.class);
            manager.when(ServerManager::getApplicationContext).thenReturn(context);
            Class.forName(NPCConversationManager.class.getName());
        }
        try (var db = mockStatic(DatabaseConnection.class);
             var rows = mockStatic(BorrowedMapper.class, call -> List.of())) {
            var connection = mock(Connection.class);
            db.when(DatabaseConnection::getConnection).thenReturn(connection);
            Class.forName(MonsterInformationProvider.class.getName());
        }
    }

    private static final int STREET=741020100, ROOM=741020101, PUBLIC=741020102;
    private static final int STALL=9410014, KING=9410015, ITEM=4031354, QUEST=8626;
    private final NPCConversationManager cm = mock(NPCConversationManager.class);
    private final Character p = mock(Character.class);
    private final EventInstanceManager run = mock(EventInstanceManager.class);
    private final MapleMap room = mock(MapleMap.class);
    private final MapleMap street = mock(MapleMap.class);
    private final Monster stall = mock(Monster.class);
    private final Monster king = mock(Monster.class);
    private AtomicInteger phase;
    private MapleMap current;

    @BeforeEach void setup() {
        current = street;
        when(cm.getPlayer()).thenReturn(p);
        when(cm.getNpc()).thenReturn(9330028);
        when(street.getId()).thenReturn(STREET);
        when(street.containsNPC(9330028)).thenReturn(true);
        when(room.getId()).thenReturn(ROOM);
        when(room.containsNPC(9330032)).thenReturn(true);
        when(room.getEventInstance()).thenReturn(run);
        when(room.countMonster(STALL)).thenReturn(1);
        when(room.dropsEnabled()).thenReturn(true);
        when(p.getMap()).thenAnswer(x -> current);
        when(p.getMapId()).thenAnswer(x -> current.getId());
        when(p.getQuestStatus(QUEST)).thenReturn((byte)1);
        when(p.isAlive()).thenReturn(true);
        when(p.isLoggedInWorld()).thenReturn(true);
        when(p.getLevel()).thenReturn(30);
        when(run.getMapInstance(ROOM)).thenReturn(room);
        when(run.getLeader()).thenReturn(p);
        when(run.getTimeLeft()).thenReturn(600L);
        when(run.getObjectProperty("nightMarketPhase")).thenAnswer(x -> phase);
        doAnswer(x -> { phase = x.getArgument(1); return null; })
                .when(run).setObjectProperty(eq("nightMarketPhase"),any());
        when(stall.getId()).thenReturn(STALL);
        when(king.getId()).thenReturn(KING);
        when(stall.getMap()).thenReturn(room);
        when(king.getMap()).thenReturn(room);
        when(king.getPosition()).thenReturn(new Point(80,70));
        var spawn = new GenericPortal(0);
        spawn.setName("sp");
        spawn.setId(0);
        spawn.setPosition(new Point(1,2));
        when(room.getPortal(0)).thenReturn(spawn);
        doAnswer(x -> { current = room; return null; }).when(p).changeMap(room,spawn);
    }

    private void enter() {
        when(p.getEventInstance()).thenReturn(run);
        NightMarketTrial.enter(run,p);
        NightMarketTrial.started(run);
        assertSame(room,current);
        verify(run).startEventTimer(900000L);
    }

    @Test void offerTracksRealQuestAndDoesNotBypassConditionOnConfirm() {
        assertEquals(ROOM,NightMarketTrial.offer(cm));
        when(p.getItemQuantity(ITEM,false)).thenReturn(1);
        assertEquals(0,NightMarketTrial.offer(cm));
        when(p.getQuestStatus(QUEST)).thenReturn((byte)2);
        assertEquals(PUBLIC,NightMarketTrial.offer(cm));
        NightMarketTrial.confirm(cm,ROOM);
        verify(cm,never()).getEventManager(anyString());
        when(p.getQuestStatus(QUEST)).thenReturn((byte)0);
        assertEquals(0,NightMarketTrial.offer(cm));
    }

    @Test void fallbackEventIsNotTheRequestedTrial() throws Exception {
        var fallback = mock(EventManager.class);
        when(fallback.getName()).thenReturn("0_EXAMPLE");
        when(cm.getEventManager("NightMarketTrial")).thenReturn(fallback);
        try (var js = GraalJSScriptEngine.create()) {
            var b = js.getBindings(ScriptContext.ENGINE_SCOPE);
            b.put("polyglot.js.allowHostAccess",true);
            b.put("polyglot.js.allowHostClassLookup",true);
            js.put("cm",cm);
            js.eval(Files.readString(Path.of("scripts/npc/9330028.js")));
            js.eval("start();action(1,1,0)");
            verify(cm).sendYesNo(anyString());
            verify(cm).sendOk(anyString());
            verify(fallback,never()).startInstance(p);
        }
    }

    @Test void scriptedTwoPhaseVictoryCreatesOnlyOneGroundItem() throws Exception {
        enter();
        var provider = mock(MonsterInformationProvider.class);
        when(provider.hasNoDropSource(ROOM,ITEM,STALL,KING)).thenReturn(true);
        try (var lookup = mockStatic(MonsterInformationProvider.class);
             var js = GraalJSScriptEngine.create()) {
            lookup.when(MonsterInformationProvider::getInstance).thenReturn(provider);
            var b = js.getBindings(ScriptContext.ENGINE_SCOPE);
            b.put("polyglot.js.allowHostAccess",true);
            b.put("polyglot.js.allowHostClassLookup",true);
            js.put("run",run);
            js.put("stall",stall);
            js.put("king",king);
            js.eval(Files.readString(Path.of("scripts/event/NightMarketTrial.js")));
            js.eval("monsterKilled(king,run,true);monsterKilled(stall,run,false)");
            assertEquals(0,phase.get());
            js.eval("monsterKilled(stall,run,true);monsterKilled(king,run,false)");
            assertEquals(1,phase.get());
            js.eval("monsterKilled(king,run,true);monsterKilled(king,run,true)");
            assertEquals(2,phase.get());
            verify(room).spawnItemDrop(eq(king),eq(p),argThat(i ->
                    i.getItemId()==ITEM && i.getQuantity()==1),any(Point.class),eq(false),eq(false));
            js.eval("scheduledTimeout(run);scheduledTimeout(run)");
            verify(run).unregisterPlayer(p);
            verify(p).changeMap(STREET,0);
            verify(run).dispose();
        }
    }

    @Test void configuredOrUnverifiedSourcesNeverGetFallbackItems() {
        enter();
        var provider = mock(MonsterInformationProvider.class);
        try (var lookup = mockStatic(MonsterInformationProvider.class)) {
            lookup.when(MonsterInformationProvider::getInstance).thenReturn(provider);
            NightMarketTrial.killed(stall,run,true);
            NightMarketTrial.killed(king,run,true);
            verify(provider).hasNoDropSource(ROOM,ITEM,STALL,KING);
            verify(room,never()).spawnItemDrop(any(),any(),any(),any(),anyBoolean(),anyBoolean());
        }
    }

    @Test void earlyExitForeignKillAndTimeoutDoNotSettle() {
        enter();
        when(stall.getMap()).thenReturn(street);
        NightMarketTrial.killed(stall,run,true);
        assertEquals(0,phase.get());
        when(stall.getMap()).thenReturn(room);
        NightMarketTrial.killed(stall,run,true);
        when(run.getTimeLeft()).thenReturn(0L);
        NightMarketTrial.killed(king,run,true);
        assertEquals(1,phase.get());
        when(p.isAlive()).thenReturn(false);
        NightMarketTrial.finish(run,p,true);
        NightMarketTrial.finish(run,p,true);
        verify(p).respawn(STREET);
        verify(run).dispose();
        verify(room,never()).spawnItemDrop(any(),any(),any(),any(),anyBoolean(),anyBoolean());
    }

    @Test void noSpawnUnregistersInsteadOfStartingAnEmptyRoom() {
        when(room.countMonster(STALL)).thenReturn(0);
        when(p.getEventInstance()).thenReturn(run);
        NightMarketTrial.enter(run,p);
        verify(run).unregisterPlayer(p);
        assertSame(street,current);
    }

    @Test void negativeSentinelAndShortPositiveRespawnsSurviveRateScaling() {
        assertEquals(-1,SpawnPoint.scaleBossRespawn(-1,0.25f));
        assertEquals(0,SpawnPoint.scaleBossRespawn(0,0.25f));
        assertEquals(1,SpawnPoint.scaleBossRespawn(1,0.25f));
        assertEquals(1800,SpawnPoint.scaleBossRespawn(7200,0.25f));
    }
}
