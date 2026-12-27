package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.status.MonsterStatus;
import org.gms.constants.skills.NightWalker;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.Packet;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterHit;
import org.gms.server.life.MonsterStats;
import org.gms.server.maps.MapleMap;
import org.gms.server.maps.Summon;
import org.gms.service.VCoreEvents;
import org.gms.support.OfflineHitFeedback;
import org.gms.support.OfflineSkillContext;
import org.gms.util.Randomizer;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.HostAccess;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.awt.Point;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
public class ShadowBatTest {
    private record Callback(long at, Runnable action, ScheduledFuture<?> task) {}
    private final PriorityQueue<Callback> queue = new PriorityQueue<>(Comparator.comparingLong(Callback::at));
    private final Character owner = mock(Character.class);
    private final MapleMap field = mock(MapleMap.class);
    private final Item claw = mock(Item.class);
    private final List<ByteBuffer> packets = new ArrayList<>();
    private final AtomicLong time = new AtomicLong();
    private Monster target;
    private MockedStatic<VCoreEvents> cores;
    private MockedStatic<SkillFactory> skills;
    private MockedStatic<TimerManager> timers;

    @BeforeEach
    void setup() {
        cores = mockStatic(VCoreEvents.class);
        skills = mockStatic(SkillFactory.class);
        timers = mockStatic(TimerManager.class);
        TimerManager timer = mock(TimerManager.class);
        timers.when(TimerManager::getInstance).thenReturn(timer);
        doAnswer(call -> {
            var step = new Callback(time.get() + (long) call.getArgument(1), call.getArgument(0),
                    mock(ScheduledFuture.class));
            queue.add(step);
            return step.task();
        }).when(timer).schedule(any(Runnable.class), anyLong());
        OfflineHitFeedback.install(field);
        when(owner.getJob()).thenReturn(Job.NIGHTWALKER4);
        when(owner.getId()).thenReturn(16);
        when(owner.getMap()).thenReturn(field);
        when(field.getCharacterById(16)).thenReturn(owner);
        when(owner.isLoggedInWorld()).thenReturn(true);
        when(owner.isAlive()).thenReturn(true);
        when(owner.getPosition()).thenReturn(new Point(0, 10));
        when(owner.getCurrentMaxHp()).thenReturn(5000);
        when(owner.calculateMaxBaseDamage(anyInt())).thenReturn(1000);
        when(owner.computeEffectiveDamageCap()).thenReturn(100_000L);
        when(owner.getSkillLevel(NightWalker.DARKNESS)).thenReturn(20);
        when(owner.getSkillLevel(NightWalker.LUCKY_SEVEN)).thenReturn(20);
        when(owner.getSkillLevel(NightWalker.TRIPLE_THROW)).thenReturn(20);
        when(owner.hasActiveBuff(NightWalker.DARKNESS)).thenReturn(true);
        Inventory equipped = mock(Inventory.class);
        when(owner.getInventory(InventoryType.EQUIPPED)).thenReturn(equipped);
        when(equipped.getItem((short) -11)).thenReturn(claw);
        when(claw.getItemId()).thenReturn(1472000);
        summon();
        target = monster(101, 100);
        when(field.getMonsters()).thenReturn(List.of(target));
        when(field.hitMonster(eq(owner), any(Monster.class), anyLong()))
                .thenAnswer(call -> MonsterHit.applied(call.getArgument(2), false));
        doAnswer(call -> {
            packets.add(ByteBuffer.wrap(call.<Packet>getArgument(1).getBytes()).order(ByteOrder.LITTLE_ENDIAN));
            return null;
        }).when(field).broadcastMessage(eq(owner), any(Packet.class), eq(true));
    }

    @AfterEach
    void close() {
        try {
            VSkillCast.leave(owner);
        } finally {
            timers.close();
            skills.close();
            cores.close();
        }
    }

    private void summon() {
        var summon = mock(Summon.class);
        when(owner.getSummonByKey(NightWalker.DARKNESS)).thenReturn(summon);
        when(summon.getSkill()).thenReturn(NightWalker.DARKNESS);
        when(summon.getSkillLevel()).thenReturn((byte) 20);
        when(summon.getPosition()).thenReturn(new Point(10, 10));
        when(summon.getOwner()).thenReturn(owner);
        when(summon.getObjectId()).thenReturn(100);
        when(field.getMapObject(100)).thenReturn(summon);
    }

    private Monster monster(int id, int x) {
        Monster mob = mock(Monster.class);
        when(mob.getObjectId()).thenReturn(id);
        when(mob.getPosition()).thenReturn(new Point(x, 10));
        when(mob.isAlive()).thenReturn(true);
        when(mob.getStats()).thenReturn(mock(MonsterStats.class));
        when(field.getMonsterByOid(id)).thenReturn(mob);
        return mob;
    }

    private void toss(int n) {
        for (int i = 0; i < n; ++i) VSkillCast.ownerAttacked(owner, NightWalker.LUCKY_SEVEN, Map.of(101, 2));
    }

    private void cast(VSkillRule rule) {
        var skill = mock(Skill.class);
        var effect = mock(StatEffect.class);
        skills.when(() -> SkillFactory.getSkill(rule.id)).thenReturn(skill);
        when(owner.getSkillLevel(rule.id)).thenReturn(30);
        when(skill.getId()).thenReturn(rule.id);
        when(skill.getMaxLevel()).thenReturn(30);
        when(skill.getEffect(30)).thenReturn(effect);
        when(effect.getSourceId()).thenReturn(rule.id);
        when(effect.getMpCon()).thenReturn((short) 1500);
        when(effect.getCooldown()).thenReturn(15);
        when(effect.getDamage()).thenReturn(990);
        when(effect.getAttackCount()).thenReturn(14);
        when(effect.getMobCount()).thenReturn(15);
        when(effect.canPayVSkillCost(owner)).thenReturn(true);
        when(effect.applyTo(owner)).thenReturn(true);
        VSkillCast.use(owner, rule.id, 12345 + time.get(), time::get);
    }

    private long effects(int id) {
        return packets.stream().filter(p -> p.limit() == 27 && p.getInt(6) == id && p.get(11) == 1)
                .filter(p -> !ShadowBat.reserved(id) || p.getInt(18) == 120).count();
    }

    private void advance(long until) {
        // 故意执行已经取消的回调，覆盖任务刚进入调度线程时的取消竞态。
        int guard = 0;
        while (!queue.isEmpty() && queue.element().at() <= until) {
            assertTrue(++guard < 100);
            var step = queue.remove();
            time.set(step.at());
            step.action().run();
        }
        time.set(until);
    }

    // 仅暴露技能菜单使用的四个接口，避免初始化依赖 Spring 的 NPC 管理器。
    public static final class Menu {
        private final Character player;
        private String text;
        private int disposals;

        Menu(Character player) {
            this.player = player;
        }

        public Character getPlayer() { return player; }
        public void sendSimple(String message) { text = message; }
        public void sendOk(String message) { text = message; }
        public void dispose() { disposals++; }
    }

    @Test
    void skillMenuCanSwitchOffAndReopenWithoutTeachingAnUnavailableSkill() throws Exception {
        var cm = new Menu(owner);
        var root = Files.isDirectory(Path.of("scripts-zh-CN")) ? Path.of("") : Path.of("gms-server");
        try (var js = Context.newBuilder("js").allowHostAccess(HostAccess.ALL)
                .allowHostClassLookup(VSkillCast.class.getName()::equals)
                .option("engine.WarnInterpreterOnly", "false").build()) {
            var bindings = js.getBindings("js");
            bindings.putMember("cm", cm);
            js.eval("js", Files.readString(root.resolve("scripts-zh-CN/BeiDouSpecial/技能学习.js")));
            var start = bindings.getMember("start");
            var action = bindings.getMember("action");
            start.executeVoid();
            assertTrue(cm.text.contains("#L12#"));
            action.executeVoid(1, 4, 12);
            assertEquals(2, VSkillCast.batMode(owner));
            assertTrue(cm.text.contains("饥饿蝙蝠"));
            start.executeVoid();
            action.executeVoid(0, 4, 10);
            assertEquals(2, VSkillCast.batMode(owner));
            start.executeVoid();
            action.executeVoid(1, 4, 10);
            assertEquals(0, VSkillCast.batMode(owner));
            start.executeVoid();
            when(owner.hasActiveBuff(NightWalker.DARKNESS)).thenReturn(false);
            action.executeVoid(1, 4, 11);
            assertEquals(-1, VSkillCast.batMode(owner));
            assertEquals(4, cm.disposals);
        }
    }

    @Test
    void noPermanentPassiveOrStandaloneChild() {
        when(owner.getSummonByKey(NightWalker.DARKNESS)).thenReturn(null);
        assertEquals(-1, VSkillCast.batMode(owner));
        assertFalse(VSkillCast.setBatMode(owner, 1));
        toss(5);
        summon();
        for (int child : new int[]{14001027, 14000027, 14000028, 14000029, 14121016, 14120017, 14120018, 14120019, 14120020}) {
            assertTrue(VSkillCast.handles(child));
            VSkillCast.use(owner, child, 0);
            VSkillCast.ownerAttacked(owner, child, Map.of(101, 15));
        }
        assertFalse(VSkillCast.handles(NightWalker.DARKNESS));
        when(owner.hasActiveBuff(NightWalker.DARKNESS)).thenReturn(false);
        toss(5);
        when(owner.hasActiveBuff(NightWalker.DARKNESS)).thenReturn(true);
        when(field.getMapObject(100)).thenReturn(null);
        toss(5);
        summon();
        when(claw.getItemId()).thenReturn(1332000);
        assertEquals(-1, VSkillCast.batMode(owner));
        toss(5);
        when(claw.getItemId()).thenReturn(1472000);
        when(owner.getSkillLevel(NightWalker.DARKNESS)).thenReturn(0);
        toss(5);
        when(owner.getSkillLevel(NightWalker.DARKNESS)).thenReturn(20);
        when(owner.getJob()).thenReturn(Job.NIGHTLORD);
        assertFalse(VSkillCast.setBatMode(owner, 2));
        toss(5);
        verify(field, never()).hitMonster(eq(owner), any(), anyLong());
        assertTrue(packets.isEmpty());
    }

    @Test
    void mutualExclusionOffResummonAndLeaveResetTheFlock() {
        when(owner.getJob()).thenReturn(Job.NIGHTWALKER1);
        assertEquals(1, VSkillCast.batMode(owner));
        assertFalse(VSkillCast.setBatMode(owner, 2));
        assertFalse(VSkillCast.setBatMode(owner, -1));
        assertFalse(VSkillCast.setBatMode(owner, 3));
        toss(3);
        when(owner.getJob()).thenReturn(Job.NIGHTWALKER4);
        assertTrue(VSkillCast.setBatMode(owner, 2));
        toss(3);
        assertTrue(VSkillCast.setBatMode(owner, 0));
        toss(9);
        assertEquals(0, VSkillCast.batMode(owner));
        summon();
        assertEquals(1, VSkillCast.batMode(owner));
        assertTrue(VSkillCast.setBatMode(owner, 2));
        toss(3);
        VSkillCast.leave(owner);
        assertEquals(1, VSkillCast.batMode(owner));
        toss(1);
        assertTrue(packets.isEmpty());
    }

    @Test
    void oneThrowNotOnePerLineOrTargetAndRavenousPrefersLargestNearbyBoss() {
        var boss = monster(102, 250);
        var other = monster(103, 451);
        when(boss.isBoss()).thenReturn(true);
        when(boss.getMaxHp()).thenReturn(5000L);
        when(other.isBoss()).thenReturn(true);
        when(other.getMaxHp()).thenReturn(7000L);
        when(field.getMonsters()).thenReturn(List.of(target, other, boss));
        assertTrue(VSkillCast.setBatMode(owner, 2));
        for (int id : new int[]{0, NightWalker.FLASH_JUMP, 4001344, 400041094, 14120018})
            VSkillCast.ownerAttacked(owner, id, Map.of(101, 2));
        VSkillCast.ownerAttacked(owner, NightWalker.LUCKY_SEVEN, Map.of());
        VSkillExpansion.rapidThrow(owner, Map.of());
        VSkillExpansion.rapidThrow(owner, Map.of(101, 0));
        VSkillExpansion.rapidThrow(owner, Map.of(999, 0));
        VSkillExpansion.rapidThrow(owner, Map.of(101, 5, 102, 5));
        VSkillExpansion.rapidFinish(owner, Map.of(101, 13, 102, 13));
        VSkillCast.ownerAttacked(owner, NightWalker.TRIPLE_THROW, Map.of(101, 3));
        assertTrue(packets.isEmpty());
        toss(1);
        advance(239);
        assertEquals(1, packets.size());
        verify(field, never()).hitMonster(eq(owner), any(), anyLong());
        verify(owner, never()).addHP(anyInt());
        when(boss.getPosition()).thenReturn(new Point(243, 12));
        advance(240);
        verify(field).hitMonster(owner, boss, 9600L);
        verify(owner).addHP(50);
        verify(owner).dptOnDamage(14120018, 9600L);
        assertEquals(1, effects(14120018));
        var p = packets.getFirst();
        assertEquals(SendOpcode.SKILL_EFFECT.getValue(), Short.toUnsignedInt(p.getShort(0)));
        assertEquals(16, p.getInt(2));
        assertEquals(20, p.get(10));
        assertEquals(4, p.get(12));
        assertEquals(0, p.getShort(14));
        assertEquals(360, p.getInt(18));
        assertEquals(1, p.get(22));
        assertEquals(250, p.getShort(23));
        assertEquals(10, p.getShort(25));
        var landed = packets.getLast();
        assertEquals(120, landed.getInt(18));
        assertEquals(243, landed.getShort(14));
        assertEquals(12, landed.getShort(16));
        assertEquals(landed.getInt(14), landed.getInt(23));
    }

    @Test
    void lethalThrowsChargeOnceEvenAfterRemovalAndNeverRedirectFromACorpse() {
        assertTrue(VSkillCast.setBatMode(owner, 2));
        Monster corpse = monster(102, 120);
        when(corpse.isAlive()).thenReturn(false);
        // 999 已移出场景，102 还在死亡动画。正段数表示服务端已经实扣，均不能追击。
        VSkillCast.ownerAttacked(owner, NightWalker.LUCKY_SEVEN, Map.of(999, 2));
        VSkillExpansion.rapidThrow(owner, Map.of(102, 5, 998, 5));
        VSkillExpansion.rapidFinish(owner, Map.of(997, 13));
        VSkillCast.ownerAttacked(owner, NightWalker.TRIPLE_THROW, Map.of(102, 3));
        verify(field, never()).hitMonster(eq(owner), any(), anyLong());
        verify(owner, never()).addHP(anyInt());
        assertTrue(packets.isEmpty());
        toss(1);
        advance(240);
        verify(field).hitMonster(owner, target, 9600L);
        assertEquals(1, effects(14120018));
    }

    @Test
    void lethalServantHitChargesEvenWhenItsTargetLeavesBeforeTheCallback() {
        var skill = mock(Skill.class);
        var effect = mock(StatEffect.class);
        skills.when(() -> SkillFactory.getSkill(NightWalker.LUCKY_SEVEN)).thenReturn(skill);
        when(skill.getMaxLevel()).thenReturn(20);
        when(skill.getEffect(20)).thenReturn(effect);
        when(effect.getDamage()).thenReturn(150);
        when(effect.getAttackCount()).thenReturn(2);
        when(effect.getMobCount()).thenReturn(1);
        assertTrue(VSkillCast.setBatMode(owner, 2));
        cast(VSkillRule.SERVANT);
        var victim = monster(102, 120);
        when(field.getMonsters()).thenReturn(List.of(target, victim));
        var removed = new AtomicBoolean();
        when(field.getMonsterByOid(102)).thenAnswer(call -> removed.get() ? null : victim);
        when(victim.isAlive()).thenAnswer(call -> !removed.get());
        when(field.hitMonster(eq(owner), eq(victim), anyLong())).thenAnswer(call -> {
            removed.set(true);
            return MonsterHit.applied(1, true);
        });
        VSkillCast.ownerAttacked(owner, NightWalker.LUCKY_SEVEN, Map.of(102, 2));
        assertTrue(removed.get());
        // 主人投掷、分身击杀各一次，第三次来自暗影投掷，第四次才消耗蝙蝠。
        VSkillExpansion.rapidThrow(owner, Map.of(101, 5));
        assertEquals(0, effects(14120018));
        VSkillExpansion.rapidThrow(owner, Map.of(101, 5));
        advance(240);
        assertEquals(1, effects(14120018));
        verify(field).hitMonster(owner, target, 9600L);
    }

    @Test
    void fifthRavenousBatUsesAffinityAndHealsOnce() {
        when(owner.getSkillLevel(ShadowBat.AFFINITY)).thenReturn(30);
        assertTrue(VSkillCast.setBatMode(owner, 2));
        toss(16);
        advance(240);
        verify(field, times(4)).hitMonster(owner, target, 9600L);
        verify(field).hitMonster(owner, target, 14400L);
        verify(owner, times(4)).addHP(50);
        verify(owner).addHP(250);
        assertEquals(5, effects(14120018));
    }

    @Test
    void shadowChecksChanceAndBouncesWithoutHittingSameMonsterTwice() {
        var next = monster(102, 151);
        var far = monster(103, 610);
        when(field.getMonsters()).thenReturn(List.of(target, next, far));
        try (var rolls = mockStatic(Randomizer.class)) {
            rolls.when(() -> Randomizer.nextInt(100)).thenReturn(50, 49);
            toss(4);
            assertTrue(packets.isEmpty());
            toss(1);
        }
        assertEquals(1, packets.size());
        var first = queue.element();
        advance(239);
        verify(field, never()).hitMonster(eq(owner), any(), anyLong());
        advance(240);
        assertEquals(1, effects(14000028));
        assertEquals(0, effects(14000029));
        assertEquals(360, packets.getLast().getInt(18));
        assertEquals(100, packets.getLast().getShort(14));
        assertEquals(151, packets.getLast().getShort(23));
        first.action().run();
        advance(479);
        verify(field, never()).hitMonster(eq(owner), eq(next), anyLong());
        advance(480);
        assertEquals(1, effects(14000029));
        assertEquals(4, packets.size());
        verify(owner).addHP(50);
        verify(field).hitMonster(owner, target, 2020L);
        verify(field).hitMonster(owner, next, 2020L);
        verify(field, never()).hitMonster(eq(owner), eq(far), anyLong());
    }

    @Test
    void noHealOrImpactOnImmunityAtArrivalOrLostKillRace() {
        assertTrue(VSkillCast.setBatMode(owner, 2));
        toss(4);
        when(target.isBuffed(MonsterStatus.WEAPON_IMMUNITY)).thenReturn(true);
        advance(240);
        verify(field, never()).hitMonster(eq(owner), any(), anyLong());
        when(target.isBuffed(MonsterStatus.WEAPON_IMMUNITY)).thenReturn(false);
        when(field.hitMonster(eq(owner), eq(target), anyLong())).thenReturn(MonsterHit.NONE);
        toss(3);
        advance(480);
        verify(owner, never()).addHP(anyInt());
        verify(owner, never()).dptOnDamage(anyInt(), anyLong());
        assertEquals(2, packets.size());
        assertEquals(0, effects(14120018));
    }

    @ParameterizedTest
    @ValueSource(strings = {"toggle", "leave", "summon", "map", "weapon", "moved", "death", "replaced", "owner"})
    void staleCallbackCannotSettle(String reason) {
        assertTrue(VSkillCast.setBatMode(owner, 2));
        toss(4);
        var step = queue.element();
        switch (reason) {
            case "toggle" -> {
                assertTrue(VSkillCast.setBatMode(owner, 0));
                assertTrue(VSkillCast.setBatMode(owner, 2));
                verify(step.task()).cancel(false);
            }
            case "leave" -> {
                VSkillCast.leave(owner);
                assertTrue(VSkillCast.setBatMode(owner, 2));
                verify(step.task()).cancel(false);
            }
            case "summon" -> summon();
            case "map" -> when(owner.getMap()).thenReturn(mock(MapleMap.class));
            case "weapon" -> when(claw.getItemId()).thenReturn(1332000);
            case "moved" -> when(target.getPosition()).thenReturn(new Point(451, 10));
            case "death" -> when(target.isAlive()).thenReturn(false);
            case "replaced" -> monster(101, 100);
            case "owner" -> when(owner.isAlive()).thenReturn(false);
            default -> fail();
        }
        advance(240);
        step.action().run();
        assertEquals(1, packets.size());
        assertEquals(360, packets.getFirst().getInt(18));
        verify(field, never()).hitMonster(eq(owner), any(), anyLong());
        verify(owner, never()).addHP(anyInt());
        verify(owner, never()).dptOnDamage(anyInt(), anyLong());
    }

    @Test
    void noLaunchOutsideRangeAndLethalPointBlankFlightStillNeedsOneReceipt() {
        assertTrue(VSkillCast.setBatMode(owner, 2));
        when(target.getPosition()).thenReturn(new Point(451, 10));
        toss(4);
        assertTrue(queue.isEmpty());
        assertTrue(packets.isEmpty());
        when(target.getPosition()).thenReturn(new Point(0, 10));
        var killed = new AtomicBoolean();
        when(target.isAlive()).thenAnswer(call -> !killed.get());
        when(field.hitMonster(eq(owner), eq(target), anyLong())).thenAnswer(call -> {
            killed.set(true);
            return MonsterHit.applied(17, true);
        });
        toss(1);
        var step = queue.element();
        advance(239);
        assertFalse(killed.get());
        advance(240);
        step.action().run();
        assertTrue(killed.get());
        assertEquals(1, effects(14120018));
        verify(field).hitMonster(owner, target, 9600L);
        verify(owner).dptOnDamage(14120018, 17L);
        verify(owner).addHP(50);
    }

    @Test
    void biteSpawnsOnlyAtActualHitLocationsAndDoesNotUseTheStoredFlock() {
        var boss = monster(102, 150);
        when(boss.isBoss()).thenReturn(true);
        var immune = monster(103, 200);
        when(immune.isBuffed(MonsterStatus.WEAPON_IMMUNITY)).thenReturn(true);
        when(field.getMonsters()).thenReturn(List.of(target, boss, immune));
        when(owner.getSkillLevel(ShadowBat.AFFINITY)).thenReturn(30);
        assertTrue(VSkillCast.setBatMode(owner, 2));
        toss(3);
        cast(VSkillRule.SHADOW_BITE);
        assertEquals(0, effects(14120020));
        advance(240);
        assertEquals(2, effects(14120020));
        for (var event : packets) {
            if (event.getInt(6) == 14120020) assertEquals(event.getInt(14), event.getInt(23));
        }
        verify(owner, times(2)).addHP(50);
        toss(1);
        advance(480);
        assertEquals(1, effects(14120018));
    }

    @Test
    void sixtySecondExpiryAndBatCanOnlyTriggerSpearOnce() {
        cast(VSkillRule.SPEAR);
        assertTrue(VSkillCast.setBatMode(owner, 2));
        for (int i = 0; i < 4; ++i) VSkillExpansion.rapidThrow(owner, Map.of(101, 5));
        assertEquals(0, effects(VSkillRule.SPEAR.id));
        advance(240);
        assertEquals(1, effects(14120018));
        assertEquals(1, effects(VSkillRule.SPEAR.id));
        for (int i = 0; i < 2; ++i) VSkillExpansion.rapidThrow(owner, Map.of(101, 5));
        advance(60_240);
        VSkillExpansion.rapidThrow(owner, Map.of(101, 5));
        advance(60_480);
        assertEquals(1, effects(14120018));
    }
}
