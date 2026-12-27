package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.status.MonsterStatus;
import org.gms.combat.element.ElementalEnchantService;
import org.gms.combat.element.ElementalSnapshot;
import org.gms.combat.stat.CombatStatProfile;
import org.gms.constants.skills.Buccaneer;
import org.gms.dao.entity.CooldownsDO;
import org.gms.model.pojo.SkillEntry;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.Packet;
import org.gms.net.server.PlayerCoolDownValueHolder;
import org.gms.server.life.ElementalEffectiveness;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterHit;
import org.gms.service.HeroOriginCooldown;
import org.gms.service.VCoreEvents;
import org.gms.support.HexaMeleeFixture;
import org.gms.support.OfflineSkillContext;
import org.gms.util.Randomizer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.awt.Point;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledFuture;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class HeroOriginTest extends HexaMeleeFixture {
    private record Task(long at, Runnable action) {}
    private final ArrayDeque<Task> pending = new ArrayDeque<>();
    private final List<byte[]> packets = new ArrayList<>();
    private final ScheduledFuture<?> timer = mock(ScheduledFuture.class);
    private final Character hero = mock(Character.class);
    private final Client client = mock(Client.class);
    private final StatEffect effect = mock(StatEffect.class);
    private final Packet opening = mock(Packet.class);
    private final HeroOriginCooldown store = mock(HeroOriginCooldown.class);
    private MockedStatic<HeroOriginCooldown> stores;
    private long now;

    @BeforeEach void prepare() throws ClassNotFoundException {
        when(hero.getId()).thenReturn(698);
        prepareCombat(client, hero, effect);
        when(hero.isLoggedInWorld()).thenReturn(true);
        when(hero.getDamageSkin()).thenReturn(17);
        when(effect.getSourceId()).thenReturn(HERO);
        when(effect.getAttackCount(hero)).thenReturn(14);
        when(effect.getMobCount(hero)).thenReturn(15);
        when(map.getMonsters()).thenReturn(List.of(target));
        stores = mockStatic(HeroOriginCooldown.class);
        stores.when(HeroOriginCooldown::getInstance).thenReturn(store);
        when(store.reserve(anyInt(), anyLong(), anyLong())).thenAnswer(call ->
                CooldownsDO.builder().id(1).charid(call.getArgument(0)).skillid(HERO)
                        .starttime(call.getArgument(1)).length(call.getArgument(2)).build());
        doAnswer(call -> {
            packets.add(call.<Packet>getArgument(0).getBytes());
            return null;
        }).when(map).broadcastMessage(any(Packet.class));
    }

    @AfterEach void stop() {
        if (stores != null) stores.close();
        HeroOrigin.leave(hero);
    }

    private ScheduledFuture<?> schedule(Runnable action, long delay) {
        assertTrue(pending.isEmpty(), "同一施放不能有两份待执行任务");
        pending.add(new Task(now + delay, action));
        return timer;
    }

    private void cast() {
        HeroOrigin.start(hero, 30, effect, opening, 100L, () -> now, this::schedule);
    }

    private void advance(long end) {
        while (!pending.isEmpty() && pending.element().at <= end) {
            var task = pending.remove();
            now = task.at;
            task.action.run();
        }
        now = end;
    }

    @Test void meleeRequestPaysOnceAndNeverReplaysTheClientDamage() {
        var skill = new Skill(HERO);
        for (int i = 0; i < 30; i++) skill.addLevelEffect(effect);
        when(hero.getSkillLevel(HERO)).thenReturn(30);
        when(hero.getEditableSkills()).thenReturn(java.util.Map.of(skill, new SkillEntry((byte) 30, 30, -1)));
        var time = mock(TimerManager.class);
        doAnswer(call -> schedule(call.getArgument(0), call.getArgument(1))).when(time).schedule(any(), anyLong());
        try (var factory = mockStatic(SkillFactory.class); var timers = mockStatic(TimerManager.class)) {
            factory.when(() -> SkillFactory.getSkill(HERO)).thenReturn(skill);
            timers.when(TimerManager::getInstance).thenReturn(time);
            attack(client, 0x12);
            attack(client, 0x12);
        }
        verify(effect).applyTo(hero);
        verify(hero).addCooldown(eq(HERO), anyLong(), eq(360_000L));
        verify(map, never()).hitMonster(any(), any(), anyLong());
        var observer = ArgumentCaptor.forClass(Packet.class);
        verify(map).broadcastMessage(eq(hero), observer.capture(), eq(false), eq(false));
        var body = ByteBuffer.wrap(observer.getValue().getBytes()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(SendOpcode.CLOSE_RANGE_ATTACK.getValue(), body.getShort());
        assertEquals(698, body.getInt());
        assertEquals(0, body.get());
        assertEquals(HERO, body.getInt(9));
        assertEquals(1, pending.size());
    }

    @Test void eightyOnePulsesUseThreeOffsetsAndOnePacketPerMonsterPerRound() {
        try (var events = mockStatic(VCoreEvents.class); var elements = mockStatic(ElementalEnchantService.class)) {
            cast();
            cast();
            verify(effect).applyTo(hero);
            verify(map).broadcastMessage(hero, opening, false, false);
            advance(839);
            assertTrue(packets.isEmpty());
            for (int i = 0; i < 81; i++) {
                int due = i < 33 ? 840 + i * 60 : i < 57 ? 4020 + (i - 33) * 30 : 5550 + (i - 57) * 30;
                assertEquals(due, pending.element().at);
                advance(due);
                assertEquals(i + 1, packets.size());
                int lines = i < 33 ? 14 : 15;
                int damage = i < 33 ? 4720 : 4700;
                var packet = ByteBuffer.wrap(packets.get(i)).order(ByteOrder.LITTLE_ENDIAN);
                assertEquals(SendOpcode.DAMAGE_MONSTER.getValue(), Short.toUnsignedInt(packet.getShort()));
                assertEquals(9, packet.getInt());
                assertEquals(damage, packet.getInt(7));
                assertEquals(17, packet.getInt(19));
                assertEquals(698, packet.getInt(27));
                assertEquals(damage, packet.getLong(31));
                assertEquals(i < 33 ? HERO : HeroOrigin.FINISH, packet.getInt(41));
                assertEquals(i, packet.get(45));
                assertEquals(lines, packet.get(46));
                packet.position(47);
                for (int line = 1; line < lines; line++) assertEquals(damage, packet.getLong());
                assertFalse(packet.hasRemaining());
            }
            advance(7080);
            assertTrue(pending.isEmpty());
            verify(map, times(33)).hitMonster(hero, target, 14L * 4720);
            verify(map, times(48)).hitMonster(hero, target, 15L * 4700);
            verify(hero, times(33)).dptOnDamage(HERO, 14L * 4720);
            verify(hero, times(48)).dptOnDamage(HeroOrigin.FINISH, 15L * 4700);
            events.verify(() -> VCoreEvents.skill(hero));
        }
    }

    @Test void onlyActualCriticalLinesSetBitsInTheOptionalLittleEndianTail() {
        var profile = new CombatStatProfile(0, 0, 0, List.of(), 0, 0, 50, 0, 1.0);
        when(hero.getCombatStatProfile()).thenReturn(profile);
        try (var events = mockStatic(VCoreEvents.class); var elements = mockStatic(ElementalEnchantService.class);
             var rng = mockStatic(Randomizer.class)) {
            rng.when(() -> Randomizer.nextInt(100)).thenReturn(0, 99, 0, 99, 99, 99, 99, 99, 0, 99, 99, 99, 99, 0);
            cast();
            advance(840);
            assertEquals(1, packets.size());
            var bytes = packets.getFirst();
            assertEquals(47 + 13 * 8 + 2, bytes.length);
            assertEquals(0x05, bytes[bytes.length - 2]);
            assertEquals(0x21, bytes[bytes.length - 1]);
        }
    }

    @Test void overkillTrimsCriticalBitsAndOnlyKeepsThePartialLastLineWhenVisible() {
        long[] lines = new long[15];
        java.util.Arrays.fill(lines, 100L);
        var partial = HeroOrigin.feedback(9, 17, 698, (byte) 0, (byte) 0, 33, lines, 117, 0x4002);
        var body = ByteBuffer.wrap(partial.getBytes()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(2, body.get(46));
        assertEquals(17L, body.getLong(47));
        assertEquals(2, body.getShort(55));
        assertEquals(57, body.limit());
        var clipped = HeroOrigin.feedback(9, 17, 698, (byte) 0, (byte) 0, 33, lines, 100, 0x4002);
        assertEquals(47, clipped.getBytes().length);
        var full = HeroOrigin.feedback(9, 17, 698, (byte) 0, (byte) 0, 33, lines, 1500, 0x4000);
        assertEquals(0x4000, ByteBuffer.wrap(full.getBytes()).order(ByteOrder.LITTLE_ENDIAN).getShort(47 + 14 * 8));
    }

    @Test void changesInReachHealthAndImmunityAreCheckedAtEachPulse() {
        try (var events = mockStatic(VCoreEvents.class); var elements = mockStatic(ElementalEnchantService.class)) {
            cast();
            when(hero.getPosition()).thenReturn(new Point(5000, 5000));
            when(target.getPosition()).thenReturn(new Point(1291, 120));
            advance(840);
            assertTrue(packets.isEmpty());
            when(target.getPosition()).thenReturn(new Point(1290, 920));
            advance(900);
            assertEquals(1, packets.size());
            when(target.isAlive()).thenReturn(false);
            advance(960);
            when(target.isAlive()).thenReturn(true);
            when(target.isBuffed(MonsterStatus.WEAPON_IMMUNITY)).thenReturn(true);
            advance(4020);
            assertEquals(1, packets.size());
            when(target.isBuffed(MonsterStatus.WEAPON_IMMUNITY)).thenReturn(false);
            when(map.hitMonster(hero, target, 15L * 4700)).thenReturn(MonsterHit.applied(4717, true));
            advance(4050);
            assertEquals(2, packets.size());
            var packet = ByteBuffer.wrap(packets.getLast()).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(2, packet.get(46));
            assertEquals(4700, packet.getLong(31));
            assertEquals(17, packet.getLong(47));
            assertEquals(55, packet.limit());
            verify(hero).dptOnDamage(HeroOrigin.FINISH, 4717);
        }
    }

    @Test void simultaneousCastersKeepTheirOwnPrimaryAndElementalHitsWhenOneChangesMaps() throws Exception {
        var other = mock(Character.class);
        var remaining = new ArrayDeque<Task>();
        when(other.getId()).thenReturn(699);
        prepareCombat(mock(Client.class), other, effect);
        when(other.isLoggedInWorld()).thenReturn(true);
        doReturn(false).when(other).skillIsCooling(HERO);
        when(other.getDamageSkin()).thenReturn(27);
        when(target.getElementalEffectiveness(any())).thenReturn(ElementalEffectiveness.NORMAL);
        try (var events = mockStatic(VCoreEvents.class); var elements = mockStatic(ElementalEnchantService.class)) {
            var service = mock(ElementalEnchantService.class);
            elements.when(ElementalEnchantService::getInstance).thenReturn(service);
            when(service.getSnapshot(hero)).thenReturn(ElementalSnapshot.builder().activeElem((byte) 1).build());
            when(service.getSnapshot(other)).thenReturn(ElementalSnapshot.EMPTY);
            cast();
            HeroOrigin.start(other, 30, effect, opening, 100L, () -> now, (job, delay) -> {
                remaining.add(new Task(now + delay, job));
                return timer;
            });
            advance(840);
            remaining.remove().action.run();
            assertEquals(3, packets.size());
            verify(hero).dptOnDamage(HERO, 66_080L + 9_912);
            verify(other).dptOnDamage(HERO, 66_080L);
            var one = ByteBuffer.wrap(packets.get(0)).order(ByteOrder.LITTLE_ENDIAN);
            var extra = ByteBuffer.wrap(packets.get(1)).order(ByteOrder.LITTLE_ENDIAN);
            var two = ByteBuffer.wrap(packets.get(2)).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(698, one.getInt(27));
            assertEquals(17, one.getInt(19));
            assertEquals(SendOpcode.ELEMENT_BONUS_DAMAGE.getValue(), extra.getShort());
            assertEquals(698, extra.getInt());
            assertEquals(9, extra.getInt());
            assertEquals(9912L, extra.getLong(12));
            assertEquals(699, two.getInt(27));
            assertEquals(27, two.getInt(19));
            when(hero.isChangingMaps()).thenReturn(true);
            advance(900);
            assertTrue(pending.isEmpty());
            remaining.remove().action.run();
            assertEquals(4, packets.size());
            assertEquals(699, ByteBuffer.wrap(packets.get(3)).order(ByteOrder.LITTLE_ENDIAN).getInt(27));
        } finally {
            HeroOrigin.leave(other);
        }
    }

    private enum DuringBroadcast { SAME_FIELD, CHANGING_MAPS, OFFLINE, LEFT_CAST }

    @ParameterizedTest
    @EnumSource(DuringBroadcast.class)
    void slowFirstHitAtDeadlineStopsTheBonusAndRemainingMonsters(DuringBroadcast state) {
        var second = mock(Monster.class);
        var stats = target.getStats();
        when(second.getObjectId()).thenReturn(10);
        when(second.getPosition()).thenReturn(new Point(1100, 120));
        when(second.getStats()).thenReturn(stats);
        when(second.isAlive()).thenReturn(true);
        when(map.getMonsters()).thenReturn(List.of(second, target));
        when(map.getMonsterByOid(10)).thenReturn(second);
        when(map.hitMonster(eq(hero), eq(second), anyLong())).thenReturn(MonsterHit.applied(500, false));
        when(target.getElementalEffectiveness(any())).thenReturn(ElementalEffectiveness.NORMAL);
        try (var events = mockStatic(VCoreEvents.class); var elements = mockStatic(ElementalEnchantService.class)) {
            var service = mock(ElementalEnchantService.class);
            elements.when(ElementalEnchantService::getInstance).thenReturn(service);
            when(service.getSnapshot(hero)).thenReturn(ElementalSnapshot.builder().activeElem((byte) 1).build());
            doAnswer(call -> {
                packets.add(call.<Packet>getArgument(0).getBytes());
                now = HeroOrigin.END;
                switch (state) {
                    case CHANGING_MAPS -> when(hero.isChangingMaps()).thenReturn(true);
                    case OFFLINE -> when(hero.isLoggedInWorld()).thenReturn(false);
                    case LEFT_CAST -> HeroOrigin.leave(hero);
                    case SAME_FIELD -> { }
                }
                return null;
            }).when(map).broadcastMessage(any(Packet.class));
            cast();
            now = HeroOrigin.END - 1;
            pending.remove().action.run();
            verify(map).hitMonster(hero, target, 66_080L);
            verify(map, times(1)).hitMonster(any(), any(), anyLong());
            if (state == DuringBroadcast.SAME_FIELD) verify(hero).dptOnDamage(HERO, 66_080L);
            else verify(hero, never()).dptOnDamage(anyInt(), anyLong());
            assertEquals(1, packets.size());
            assertTrue(pending.isEmpty());
        }
    }

    @Test void leaveAndStaleCallbacksCannotReactivateAnOldCast() {
        try (var events = mockStatic(VCoreEvents.class); var elements = mockStatic(ElementalEnchantService.class)) {
            cast();
            var first = pending.element();
            advance(840);
            first.action.run();
            assertEquals(1, packets.size());
            var second = pending.remove();
            VSkillCast.leave(hero);
            verify(timer).cancel(false);
            doReturn(false).when(hero).skillIsCooling(HERO);
            cast();
            second.action.run();
            assertEquals(1, packets.size());
            when(hero.isAlive()).thenReturn(false);
            advance(1680);
            assertTrue(pending.isEmpty());
            assertEquals(1, packets.size());
        }
    }

    @Test void legacyTemplateProtectsOnlyTheOriginFromRuneAndCoreResets() {
        assertTrue(new Skill(HERO).isNotCooltimeReset());
        assertFalse(new Skill(1121008).isNotCooltimeReset());
    }

    @Test void timeLeapKeepsTheLiveOriginAndNeverConfirmsAStaleOrdinaryReset() {
        when(hero.getJob()).thenReturn(Job.HERO);
        when(hero.getAllCooldowns()).thenReturn(List.of(
                new PlayerCoolDownValueHolder(HERO, 100, 360000),
                new PlayerCoolDownValueHolder(Buccaneer.TIME_LEAP, 100, 300000),
                new PlayerCoolDownValueHolder(1121008, 110, 9000),
                new PlayerCoolDownValueHolder(1121010, 130, 5000)));
        when(hero.reduceVCoreCooldown(1121008, 110, 9000, 1000, 0)).thenReturn(true);
        StatEffect.applyTimeLeap(hero, 1000);
        verify(hero, never()).removeAllCooldownsExcept(anyInt(), anyBoolean());
        verify(hero, times(2)).reduceVCoreCooldown(anyInt(), anyLong(), anyLong(), anyLong(), eq(0L));
        verify(hero).reduceVCoreCooldown(1121008, 110, 9000, 1000, 0);
        verify(hero).reduceVCoreCooldown(1121010, 130, 5000, 1000, 0);
        verify(hero).sendPacket(any(Packet.class));
    }

    @Test void timeLeapKeepsTheOriginalPathForOtherJobs() {
        when(hero.getJob()).thenReturn(Job.BUCCANEER);
        StatEffect.applyTimeLeap(hero, 1000);
        verify(hero).removeAllCooldownsExcept(Buccaneer.TIME_LEAP, true);
        verify(hero, never()).getAllCooldowns();
    }

    @Test void durableCooldownRefusalDoesNotPayOrArmAndCanRetryLater() {
        doReturn(null).when(store).reserve(698, 100L, 360000L);
        cast();
        verify(effect, never()).applyTo(hero);
        verify(hero, never()).addCooldown(anyInt(), anyLong(), anyLong());
        verify(map, never()).broadcastMessage(eq(hero), any(Packet.class), anyBoolean(), anyBoolean());
        assertTrue(pending.isEmpty());
        var row = CooldownsDO.builder().id(17).charid(698).skillid(HERO).starttime(6500L).length(360000L).build();
        doAnswer(call -> { now = 6400; return row; }).when(store).reserve(698, 100L, 360000L);
        try (var events = mockStatic(VCoreEvents.class)) {
            cast();
        }
        assertEquals(7240, pending.element().at());
        verify(hero).addCooldown(HERO, 6500, 360000);
        verify(store, never()).cancel(any());
    }

    @Test void fieldChangeDuringReservationReleasesOnlyThisClaim() {
        var row = CooldownsDO.builder().id(18).charid(698).skillid(HERO).build();
        doAnswer(call -> { HeroOrigin.leave(hero); return row; }).when(store).reserve(698, 100L, 360000L);
        cast();
        verify(store).cancel(same(row));
        verify(effect, never()).applyTo(hero);
        verify(hero, never()).addCooldown(anyInt(), anyLong(), anyLong());
        assertTrue(pending.isEmpty());
    }

    @Test void failedPaymentOrWrongJobDoesNotArmTheSkillOrSpendCooldown() {
        when(hero.getJob()).thenReturn(Job.PALADIN);
        cast();
        verify(effect, never()).applyTo(hero);
        when(hero.getJob()).thenReturn(Job.HERO);
        when(effect.applyTo(hero)).thenReturn(false);
        cast();
        verify(store).cancel(argThat(row -> row.getId() == 1 && row.getCharid() == 698));
        verify(effect).applyTo(hero);
        verify(hero, never()).addCooldown(anyInt(), anyLong(), anyLong());
        verify(map, never()).broadcastMessage(eq(hero), any(Packet.class), anyBoolean(), anyBoolean());
        assertTrue(pending.isEmpty());
    }
}
