package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Disease;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.status.MonsterStatus;
import org.gms.net.packet.Packet;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterHit;
import org.gms.server.life.MonsterStats;
import org.gms.server.maps.MapObject;
import org.gms.server.maps.MapleMap;
import org.gms.service.VCoreEvents;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.gms.support.OfflineSkillContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class BlessedHammerTest {
    private static final int MAIN = 400011052;
    private static final int FORM = 400011053;
    private final Character owner = mock(Character.class);
    private final Item weapon = mock(Item.class);
    private final MapleMap field = mock(MapleMap.class);
    private final StatEffect cost = mock(StatEffect.class);
    private final StatEffect form = mock(StatEffect.class);
    private final TimerManager timer = mock(TimerManager.class);
    private final ScheduledFuture<?> task = mock(ScheduledFuture.class);
    private final List<Runnable> ticks = new ArrayList<>();
    private final AtomicLong time = new AtomicLong();
    private MockedStatic<SkillFactory> skills;
    private MockedStatic<TimerManager> timers;
    private MockedStatic<VCoreEvents> special;

    @BeforeEach
    void setup() {
        skills = mockStatic(SkillFactory.class);
        timers = mockStatic(TimerManager.class);
        special = mockStatic(VCoreEvents.class);
        timers.when(TimerManager::getInstance).thenReturn(timer);
        doAnswer(call -> {
            ticks.add(call.getArgument(0));
            return task;
        }).when(timer).schedule(any(Runnable.class), anyLong());
        Inventory equipped = mock(Inventory.class);
        when(owner.getInventory(InventoryType.EQUIPPED)).thenReturn(equipped);
        when(equipped.getItem((short) -11)).thenReturn(weapon);
        when(weapon.getItemId()).thenReturn(1302056);
        when(owner.getId()).thenReturn(200);
        when(owner.getJob()).thenReturn(Job.PALADIN);
        when(owner.getSkillLevel(MAIN)).thenReturn(25);
        when(owner.getMap()).thenReturn(field);
        when(field.getCharacterById(200)).thenReturn(owner);
        when(owner.isAlive()).thenReturn(true);
        when(owner.isLoggedInWorld()).thenReturn(true);
        when(owner.getPosition()).thenReturn(new Point(0, 0));
        when(owner.calculateMaxBaseDamage(anyInt())).thenReturn(1000);
        when(owner.computeEffectiveDamageCap()).thenReturn(50000L);
        Skill skill = mock(Skill.class);
        Skill active = mock(Skill.class);
        when(skill.getId()).thenReturn(MAIN);
        when(skill.getMaxLevel()).thenReturn(30);
        when(active.getMaxLevel()).thenReturn(30);
        when(skill.getEffect(25)).thenReturn(cost);
        when(active.getEffect(25)).thenReturn(form);
        skills.when(() -> SkillFactory.getSkill(MAIN)).thenReturn(skill);
        skills.when(() -> SkillFactory.getSkill(FORM)).thenReturn(active);
        when(cost.canPayVSkillCost(owner)).thenReturn(true);
        when(cost.getMpCon()).thenReturn((short) 1000);
        when(cost.getCooldown()).thenReturn(60);
        when(cost.applyTo(owner)).thenReturn(true);
        when(form.getAttackCount()).thenReturn(4);
        when(form.getMobCount()).thenReturn(8);
        when(form.getDamage()).thenReturn(1050);
        when(form.getDuration()).thenReturn(30000);
        when(form.attackDelayMillis()).thenReturn(1800);
        when(form.hasBoundingBox()).thenReturn(true);
        when(form.calculateBoundingBox(any(Point.class), anyBoolean()))
                .thenReturn(new Rectangle(-210, -245, 420, 420));
    }

    @AfterEach
    void close() {
        try {
            BlessedHammer.leave(owner);
        } finally {
            special.close();
            timers.close();
            skills.close();
        }
    }

    private void press() {
        BlessedHammer.use(owner, 12345L, time::get);
    }

    @Test
    void toggleSendsOneStartAndOneStopWithoutRepeatingCostOrResettingCooldown() {
        press();
        when(owner.skillIsCooling(MAIN)).thenReturn(true);
        press();
        press();
        verify(cost).applyTo(owner);
        verify(owner).addCooldown(MAIN, 12345L, 60000L);
        verify(owner, never()).removeCooldown(anyInt());
        verify(task).cancel(false);
        var packet = ArgumentCaptor.forClass(Packet.class);
        verify(field, times(2)).broadcastMessage(eq(owner), packet.capture(), eq(true));
        assertArrayEquals(PacketCreator.skillEffect(owner, MAIN, 25, (byte) 0, 4, (byte) 0).getBytes(),
                packet.getAllValues().get(0).getBytes());
        assertArrayEquals(PacketCreator.skillCancel(owner, MAIN).getBytes(), packet.getValue().getBytes());
        special.verify(() -> VCoreEvents.skill(owner));
        ticks.getFirst().run();
        verify(field, never()).getMonsters();
    }

    @Test
    void requiresPaladinSourceLevelAndActualManaRegardlessOfHiddenFormRecord() {
        when(owner.getJob()).thenReturn(Job.HERO);
        press();
        when(owner.getJob()).thenReturn(Job.PALADIN);
        when(owner.getSkillLevel(FORM)).thenReturn(30);
        when(owner.getSkillLevel(MAIN)).thenReturn(0);
        press();
        when(owner.getSkillLevel(MAIN)).thenReturn(25);
        when(cost.canPayVSkillCost(owner)).thenReturn(false);
        press();
        when(cost.canPayVSkillCost(owner)).thenReturn(true);
        when(cost.applyTo(owner)).thenReturn(false);
        press();
        verify(cost).applyTo(owner);
        verify(owner, never()).addCooldown(anyInt(), anyLong(), anyLong());
        assertTrue(ticks.isEmpty());
    }

    @Test
    void hiddenFormCanNeitherStartNorEndAndSwappingToWrongWeaponStopsBeforeHits() {
        BlessedHammer.use(owner, FORM, 12345L);
        when(weapon.getItemId()).thenReturn(1312000);
        press();
        verify(cost, never()).applyTo(owner);
        for (int type : new int[]{130, 132, 140, 142}) {
            when(weapon.getItemId()).thenReturn(type * 10000);
            press();
            BlessedHammer.use(owner, FORM, 12345L);
            verify(task, times(ticks.size() - 1)).cancel(false);
            when(weapon.getItemId()).thenReturn(1472000);
            ticks.getLast().run();
        }
        verify(cost, times(4)).applyTo(owner);
        verify(task, times(4)).cancel(false);
        verify(field, never()).getMonsters();
    }

    @Test
    void leavingTwiceOrAnOldTimerCannotStopANewCast() {
        press();
        BlessedHammer.leave(owner);
        BlessedHammer.leave(owner);
        press();
        ticks.getFirst().run();
        assertEquals(2, ticks.size());
        verify(task).cancel(false);
        verify(field, never()).getMonsters();
    }

    @Test
    void sealedOrStunnedOwnerCanStopButCannotStart() {
        when(owner.hasDisease(Disease.SEAL)).thenReturn(true);
        press();
        when(owner.hasDisease(Disease.SEAL)).thenReturn(false);
        when(owner.hasDisease(Disease.STUN)).thenReturn(true);
        press();
        verify(cost, never()).applyTo(owner);
        when(owner.hasDisease(Disease.STUN)).thenReturn(false);
        press();
        when(owner.hasDisease(Disease.SEAL)).thenReturn(true);
        press();
        verify(cost).applyTo(owner);
        verify(task).cancel(false);
    }

    @Test
    void lastHitThatChangesMapDoesNotTriggerSpecialCoreInNextMap() {
        var monster = mock(Monster.class);
        when(monster.getStats()).thenReturn(mock(MonsterStats.class));
        when(monster.getPosition()).thenReturn(new Point(120, 0));
        when(monster.isAlive()).thenReturn(true);
        when(monster.getObjectId()).thenReturn(456);
        when(monster.getHp()).thenReturn(100000L, 90000L, 90000L, 80000L, 80000L, 70000L, 70000L, 0L);
        when(field.getMonsters()).thenReturn(List.of(monster));
        when(field.getMonsterByOid(456)).thenReturn(monster);
        var next = mock(MapleMap.class);
        when(field.hitMonster(eq(owner), eq(monster), anyLong()))
                .thenAnswer(call -> MonsterHit.applied(call.getArgument(2), false))
                .thenAnswer(call -> MonsterHit.applied(call.getArgument(2), false))
                .thenAnswer(call -> MonsterHit.applied(call.getArgument(2), false))
                .thenAnswer(call -> {
                    when(owner.getMap()).thenReturn(next);
                    return MonsterHit.applied(1, true);
                });
        press();
        ticks.getFirst().run();
        verify(field, times(4)).hitMonster(eq(owner), eq(monster), anyLong());
        special.verify(() -> VCoreEvents.attack(eq(owner), any()), never());
        verify(task).cancel(false);
    }

    @Test
    void deathMapChangeAndRelogInvalidatePendingHits() {
        press();
        when(owner.isAlive()).thenReturn(false);
        ticks.getFirst().run();
        when(owner.isAlive()).thenReturn(true);
        press();
        when(owner.getMap()).thenReturn(mock(MapleMap.class));
        ticks.get(1).run();
        when(owner.getMap()).thenReturn(field);
        press();
        when(field.getCharacterById(200)).thenReturn(mock(Character.class));
        ticks.get(2).run();
        verify(task, times(3)).cancel(false);
        verify(field, never()).getMonsters();
    }

    @Test
    void expirationEndsAtThirtySecondsWithoutAFinalTick() {
        press();
        time.set(28800);
        ticks.getFirst().run();
        verify(timer).schedule(any(Runnable.class), eq(1200L));
        time.set(30000);
        ticks.get(1).run();
        verify(field).getMonsters();
        verify(task).cancel(false);
    }

    @Test
    void nearestEightLiveEnemiesReceiveFourBoundedLinesPerTick() {
        List<MapObject> mobs = new ArrayList<>();
        MonsterStats stats = mock(MonsterStats.class);
        when(stats.getPDDamage()).thenReturn(50);
        for (int i = 1; i <= 10; i++) {
            Monster monster = mock(Monster.class);
            when(monster.getPosition()).thenReturn(new Point(i * 22, 0));
            when(monster.isAlive()).thenReturn(true);
            when(monster.getStats()).thenReturn(stats);
            when(monster.getObjectId()).thenReturn(i);
            when(field.getMonsterByOid(i)).thenReturn(monster);
            AtomicLong hp = new AtomicLong(150000);
            when(monster.getHp()).thenAnswer(call -> hp.getAndAdd(-10450));
            mobs.add(monster);
        }
        when(field.getMonsters()).thenReturn(mobs);
        when(field.hitMonster(eq(owner), any(Monster.class), anyLong()))
                .thenAnswer(call -> MonsterHit.applied(call.getArgument(2), false));
        press();
        verify(timer).schedule(any(Runnable.class), eq(1800L));
        time.set(1800);
        ticks.getFirst().run();
        verify(field, times(32)).hitMonster(eq(owner), any(Monster.class), eq(10450L));
        verify(field, never()).hitMonster(eq(owner), eq((Monster) mobs.get(8)), anyLong());
        verify(field, never()).hitMonster(eq(owner), eq((Monster) mobs.get(9)), anyLong());
        when(owner.computeEffectiveDamageCap()).thenReturn(600L);
        when(((Monster) mobs.get(0)).isBuffed(MonsterStatus.WEAPON_IMMUNITY)).thenReturn(true);
        time.set(3600);
        ticks.get(1).run();
        verify(field, times(28)).hitMonster(eq(owner), any(Monster.class), eq(600L));
        verify(cost).applyTo(owner);
    }
}
