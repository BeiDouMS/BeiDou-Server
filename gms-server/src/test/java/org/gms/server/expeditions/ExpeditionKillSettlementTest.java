package org.gms.server.expeditions;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.gms.client.Character;
import org.gms.net.packet.Packet;
import org.gms.scripting.event.EventInstanceManager;
import org.gms.server.expeditions.ExpeditionBossAuditStore.AuditRow;
import org.gms.server.life.Monster;
import org.gms.server.maps.MapleMap;
import org.gms.service.persistence.ExpeditionBossAuditDataService;
import org.gms.support.OfflineGameContext;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Timestamp;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.gms.server.expeditions.Expedition.isFinalBoss;
import static org.gms.server.expeditions.ExpeditionType.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 仅模拟事件、玩家、持久层与发包，不启动服务或访问数据库。 */
@ExtendWith(OfflineGameContext.class)
class ExpeditionKillSettlementTest {
    @TempDir Path pending;

    @Test
    void transformationsUseOneHpPoolWithoutRecountingCallbacksOrRewards() {
        var phases = new Expedition.PhaseDamage();
        assertTrue(Expedition.PhaseDamage.accepts(PIERRE,105200211,8900100,false,true));
        assertTrue(Expedition.PhaseDamage.accepts(CQ,105200311,8920103,true,false));
        assertFalse(Expedition.PhaseDamage.accepts(PIERRE,105200211,8900100,true,false));
        assertFalse(Expedition.PhaseDamage.accepts(PIERRE,105200211,8900103,true,false));
        assertFalse(Expedition.PhaseDamage.accepts(CQ,105200311,8920106,true,false));
        assertFalse(Expedition.PhaseDamage.accepts(CQ,105200311,8920102,false,false));
        assertFalse(Expedition.PhaseDamage.accepts(CQ,105200211,8920102,false,true));
        phases.record(8, Map.of(2, 60L, 3, 30L));
        phases.record(8, Map.of(2, 60L, 3, 30L));
        phases.record(9, Map.of(2, 25L));
        assertEquals(Map.of(2, 85L, 3, 35L), phases.combined(11, Map.of(3, 5L)));
        assertEquals(Map.of(2, 85L, 3, 30L), phases.combined(9, Map.of(2, 25L)));
    }

    @Test
    void onlyFinalFormsInTheRightFieldCanBeCandidates() {
        assertTrue(isFinalBoss(BALROG_NORMAL, 105100300, 8830000));
        assertTrue(isFinalBoss(BALROG_EASY, 105100400, 8830007));
        for (int i = 1; i <= 6; i++) {
            assertFalse(isFinalBoss(BALROG_NORMAL, 105100300, 8830000 + i));
            assertFalse(isFinalBoss(BALROG_EASY, 105100400, 8830007 + i));
        }
        for (var type : List.of(ZAKUM, CHAOS_ZAKUM)) {
            for (int id = 8800000; id <= 8800010; id++) {
                assertEquals(id == 8800002, isFinalBoss(type, 280030000, id));
            }
        }
        for (var type : List.of(HORNTAIL, CHAOS_HORNTAIL)) {
            assertFalse(isFinalBoss(type, 240060000, 8810018));
            for (int id = 8810000; id <= 8810026; id++) {
                assertEquals(id == 8810018, isFinalBoss(type, 240060200, id));
            }
        }
        assertTrue(isFinalBoss(PINKBEAN, 270050100, 8820001));
        assertFalse(isFinalBoss(PINKBEAN, 270050100, 8820000));
        assertFalse(isFinalBoss(PINKBEAN, 270050100, 8820006));
        assertTrue(isFinalBoss(SCARGA, 551030200, 9420544));
        assertTrue(isFinalBoss(SCARGA, 551030200, 9420549));
        assertFalse(isFinalBoss(SCARGA, 551030200, 9420546));
        assertTrue(isFinalBoss(SHOWA, 801040100, 9400300));
        assertFalse(isFinalBoss(SHOWA, 801040101, 9400114));
        assertFalse(isFinalBoss(CWKPQ, 610030400, 9400594));
        for (var type : List.of(PIERRE, CQ, VONBON, VELLUM, AKAYRUM)) {
            assertTrue(isFinalBoss(type, type.getBattleMap(), type.getFinalMob()));
            assertFalse(isFinalBoss(type, type.getLobbyMap(), type.getFinalMob()));
            assertFalse(isFinalBoss(type, type.getBattleMap(), type.getFinalMob() + 1));
        }
    }

    private static AuditRow scarga(int mob) {
        return new AuditRow(0, 1, SCARGA.name(), mob, "boss", 11, "lead",
                1L, 80001L, 80000L, 1, 1, 11, "lead", 11, "lead", 100L, 100L, "[]");
    }

    @Test
    void scargaRequiresTwoDistinctFinalFormsAndTheSameClearedInstance() {
        var event = mock(EventInstanceManager.class);
        var other = mock(EventInstanceManager.class);
        var first = scarga(9420544);
        var second = scarga(9420549);
        when(event.isEventCleared()).thenReturn(true);
        when(other.isEventCleared()).thenReturn(true);
        var onlyOne = new Expedition.KillSettlement();
        onlyOne.capture(event, first, Map.of());
        onlyOne.capture(event, first, Map.of());
        onlyOne.capture(other, second, Map.of());
        assertNull(onlyOne.claim(true));

        var aborted = new Expedition.KillSettlement();
        aborted.capture(event, first, Map.of());
        aborted.capture(event, second, Map.of());
        assertNull(aborted.claim(false));
        assertNull(aborted.claim(true));

        var forcedExit = new Expedition.KillSettlement();
        when(event.isEventCleared()).thenReturn(false);
        forcedExit.capture(event, first, Map.of());
        forcedExit.capture(event, second, Map.of());
        assertNull(forcedExit.claim(true));
        when(event.isEventCleared()).thenReturn(true);
        assertNull(forcedExit.claim(true));

        var cleared = new Expedition.KillSettlement();
        cleared.capture(event, second, Map.of());
        cleared.capture(event, first, Map.of());
        assertSame(first, cleared.claim(true));
    }

    @Test
    void concurrentClaimsHaveOneWriterAndRetryOnlyAfterFailure() throws Exception {
        var event = mock(EventInstanceManager.class);
        var state = new Expedition.KillSettlement();
        var last = scarga(9420549);
        state.capture(event, scarga(9420544), Map.of());
        state.capture(event, last, Map.of());
        when(event.isEventCleared()).thenReturn(true);
        Callable<Boolean> claim = () -> state.claim(true) != null;
        int winners = 0;
        try (var pool = Executors.newFixedThreadPool(4)) {
            for (var result : pool.invokeAll(Collections.nCopies(24, claim))) {
                if (result.get()) winners++;
            }
        }
        assertEquals(1, winners);
        state.finish(false);
        assertSame(last, state.claim(true));
        state.finish(true);
        state.capture(event, last, Map.of());
        assertNull(state.claim(true));
    }

    @Test
    void noAnnouncementOnZeroRowsAndLinkedHorntailAnnouncesOnceAfterInsert() throws Throwable {
        withMessages(() -> checkInsertAndAnnouncement(false));
    }

    @Test
    void recoveredBeforeSecondCallbackDoesNotRepublish() throws Throwable {
        withMessages(() -> checkInsertAndAnnouncement(true));
    }

    @Test
    void twoMembersKeepFinalBlowAndCombinedMvpSeparate() throws Throwable {
        withMessages(() -> {
            checkTeamSettlement(PIERRE, 8900103, false);
            checkTeamSettlement(CQ, 8920106, false);
        });
    }

    @Test
    void onlineFormerMemberKeepsDamageButNotPartyFlagOrNotice() throws Throwable {
        withMessages(() -> checkTeamSettlement(PIERRE, 8900103, true));
    }

    private void checkTeamSettlement(ExpeditionType type, int rewardId, boolean left) throws Exception {
        var killer = mock(Character.class);
        var main = mock(Character.class);
        var field = mock(MapleMap.class, RETURNS_DEEP_STUBS);
        var event = mock(EventInstanceManager.class);
        when(killer.getId()).thenReturn(22);
        when(killer.getName()).thenReturn("LastHit");
        when(main.getId()).thenReturn(11);
        when(main.getName()).thenReturn("Main");
        when(killer.getMap()).thenReturn(field);
        when(killer.getEventInstance()).thenReturn(event);
        when(main.getEventInstance()).thenReturn(event);
        when(main.getMap()).thenReturn(field);
        when(event.getPlayerById(11)).thenReturn(main);
        when(field.getEventInstance()).thenReturn(event);
        when(field.getId()).thenReturn(type.getBattleMap());
        when(event.getTimeLeft()).thenReturn(120000L);
        when(event.getPlayerById(22)).thenReturn(killer);
        var run = new Expedition(killer, type, true, 1, 30) {
            @Override public List<Character> getActiveMembers() { return List.of(killer, main); }
        };
        var start = Expedition.class.getDeclaredField("startTime");
        start.setAccessible(true);
        start.setLong(run, System.currentTimeMillis() - 83000L);
        var form = mock(Monster.class);
        when(form.getMap()).thenReturn(field);
        when(form.getId()).thenReturn(type.getFinalMob()+1);
        when(form.getObjectId()).thenReturn(100);
        when(form.getTakenDamageSnapshot()).thenReturn(Map.of(11, 140L, 22, 10L));
        run.recordPhase(event, form, true);
        run.recordPhase(event, form, true);
        if (left) {
            when(event.getPlayerById(11)).thenReturn(null);
            when(main.getEventInstance()).thenReturn(null);
            when(main.getMap()).thenReturn(null);
        }
        var reward = mock(Monster.class);
        when(reward.getMap()).thenReturn(field);
        when(reward.getId()).thenReturn(rewardId);
        when(reward.getObjectId()).thenReturn(101);
        when(reward.getTakenDamageSnapshot()).thenReturn(Map.of(22, 999L));
        run.recordPhase(event, reward, true);
        var boss = mock(Monster.class);
        when(boss.getMap()).thenReturn(field);
        when(boss.getName()).thenReturn(type.name());
        when(boss.getId()).thenReturn(type.getFinalMob());
        when(boss.getObjectId()).thenReturn(102);
        when(boss.getHighestDamagerId()).thenReturn(22);
        when(boss.getTakenDamageSnapshot()).thenReturn(Map.of(11, 10L, 22, 40L));
        var count = new AtomicInteger();
        var notice = mock(Packet.class);
        try (var store = mockStatic(ExpeditionBossAuditStore.class);
             var events = mockStatic(ExpeditionEventStore.class);
             var packets = mockStatic(PacketCreator.class)) {
            packets.when(() -> PacketCreator.serverNotice(eq(0), anyString())).thenReturn(notice);
            store.when(() -> ExpeditionBossAuditStore.buildDamageDetailJson(
                    anyMap(), anyMap(), anyInt(), anySet(), anyLong())).thenCallRealMethod();
            store.when(() -> ExpeditionBossAuditStore.insert(any())).thenAnswer(call -> {
                AuditRow row = call.getArgument(0);
                assertEquals(2, row.participantCount());
                assertEquals(left ? 1 : 2, row.partyMemberCount());
                assertEquals(22, row.killerCid());
                assertEquals(11, row.mvpCid());
                assertEquals(150L, row.mvpDamage());
                assertEquals(200L, row.totalDamage());
                var detail = new ObjectMapper().readTree(row.damageDetailJson());
                assertEquals(2, detail.size());
                var expected = new HashMap<>(Map.of(11, 150L, 22, 50L));
                for (var member : detail) {
                    int cid = member.get("cid").asInt();
                    assertEquals(expected.remove(cid), Long.valueOf(member.get("damage").asLong()));
                    boolean mvp = cid == 11;
                    assertEquals(!left || cid == 22, member.get("inParty").asBoolean());
                    assertEquals(mvp, member.get("isMvp").asBoolean());
                    assertEquals(mvp ? 75.0 : 25.0, member.get("ratio").asDouble());
                }
                assertTrue(expected.isEmpty());
                count.incrementAndGet();
                return true;
            });
            run.monsterKilled(killer, boss);
            assertEquals(0, count.get());
            // 胜利脚本可以在结算前清掉地图与实例关联。击杀时在场的人仍应收到一次通知。
            when(event.getPlayerById(22)).thenReturn(null);
            when(killer.getEventInstance()).thenReturn(null);
            when(event.isEventCleared()).thenReturn(true);
            run.settleKill(true);
            run.settleKill(true);
            assertEquals(1, count.get());
            verify(killer).sendPacket(notice);
            verify(main, times(left ? 0 : 1)).sendPacket(notice);
        }
    }

    private void withMessages(Executable check) throws Throwable {
        // Channel resolves ServiceProperty in its static initializer, after
        // OfflineGameContext has already released its bootstrap mock.
        var context = mock(org.springframework.context.ApplicationContext.class);
        when(context.getBean(ExpeditionBossAuditRetry.class))
                .thenReturn(new ExpeditionBossAuditRetry(pending, ExpeditionBossAuditStore::writeOnce));
        var settings = new org.gms.property.ServiceProperty();
        settings.setLanguage("zh-CN");
        when(context.getBean(org.gms.property.ServiceProperty.class)).thenReturn(settings);
        var sources = new org.gms.config.I18nConfig();
        when(context.getBean("messageSource", org.springframework.context.MessageSource.class)).thenReturn(sources.messageSource());
        when(context.getBean("logSource", org.springframework.context.MessageSource.class)).thenReturn(sources.logSource());
        try (var manager = mockStatic(org.gms.manager.ServerManager.class)) {
            manager.when(org.gms.manager.ServerManager::getApplicationContext).thenReturn(context);
            check.execute();
        }
    }

    private void checkInsertAndAnnouncement(boolean recovered) throws Exception {
        var hero = mock(Character.class);
        var map = mock(MapleMap.class, RETURNS_DEEP_STUBS);
        var event = mock(EventInstanceManager.class);
        when(hero.getId()).thenReturn(11);
        when(hero.getName()).thenReturn("hero");
        when(hero.getMap()).thenReturn(map);
        when(hero.getEventInstance()).thenReturn(event);
        when(map.getEventInstance()).thenReturn(event);
        when(map.getId()).thenReturn(240060200);
        when(event.getTimeLeft()).thenReturn(60000L);
        when(event.getPlayerById(11)).thenReturn(hero);
        var mob = mock(Monster.class);
        when(mob.getMap()).thenReturn(map);
        when(mob.getName()).thenReturn("dragon");
        when(mob.getId()).thenReturn(8810018);
        when(mob.getTakenDamageSnapshot()).thenReturn(Map.of());
        var run = new Expedition(hero, HORNTAIL, true, 1, 30) {
            @Override public List<Character> getActiveMembers() { return List.of(hero); }
        };
        var start = Expedition.class.getDeclaredField("startTime");
        start.setAccessible(true);
        start.setLong(run, System.currentTimeMillis() - 85000L);
        var calls = new AtomicInteger();
        var service = mock(ExpeditionBossAuditDataService.class, invocation -> {
            if (invocation.getMethod().getName().equals("insertInsertExpeditionBossKillLog")) {
                assertEquals(8810018, (int) invocation.getArgument(3));
                assertTrue(run.getBossLogs().isEmpty());
                verify(hero, never()).sendPacket(any());
                return calls.getAndIncrement() == 0 ? 0 : 1;
            }
            return RETURNS_DEFAULTS.answer(invocation);
        });
        var packet = mock(Packet.class);
        var connection = mock(Connection.class);
        when(connection.getAutoCommit()).thenReturn(true);
        when(service.connection()).thenReturn(connection);
        when(service.acquireAuditLock(anyString())).thenReturn(1);
        when(service.releaseAuditLock(anyString())).thenReturn(1);
        if (recovered) {
            when(service.auditRecorded(anyInt(), anyInt(), anyString(), anyInt(), any(Timestamp.class),
                    any(Timestamp.class), anyLong(), any(), any(), anyLong())).thenReturn(false, true);
        }
        try (var store = mockStatic(ExpeditionBossAuditDataService.class);
             var events = mockStatic(ExpeditionEventStore.class);
             var packets = mockStatic(PacketCreator.class)) {
            store.when(ExpeditionBossAuditDataService::open).thenReturn(service);
            packets.when(() -> PacketCreator.serverNotice(eq(0), anyString())).thenReturn(packet);
            run.monsterKilled(hero, mob); // 无本体伤害且部件未齐，不能占据名额
            when(map.isHorntailDefeated()).thenReturn(true);
            run.monsterKilled(hero, mob);
            run.monsterKilled(hero, mob);
            assertEquals(0, calls.get());
            when(event.isEventCleared()).thenReturn(true);
            run.settleKill(true);
            assertEquals(1, calls.get());
            assertTrue(run.getBossLogs().isEmpty());
            verify(hero, never()).sendPacket(any());
            events.verifyNoInteractions();
            run.settleKill(true);
            run.settleKill(true);
            if (recovered) {
                assertEquals(1, calls.get());
                assertTrue(run.getBossLogs().isEmpty());
                verify(hero, never()).sendPacket(any());
                events.verifyNoInteractions();
                return;
            }
            assertEquals(2, calls.get());
            assertEquals(1, run.getBossLogs().size());
            verify(hero).sendPacket(packet);
            events.verify(() -> ExpeditionEventStore.logEvent(anyInt(), anyInt(), eq(HORNTAIL.name()),
                    eq(11), eq("hero"), eq(ExpeditionEventStore.EV_KILL), anyString()));
        }
    }
}
