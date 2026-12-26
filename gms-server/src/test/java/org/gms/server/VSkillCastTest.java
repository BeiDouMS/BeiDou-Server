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
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.Packet;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterStats;
import org.gms.server.maps.FieldLimit;
import org.gms.server.maps.MapleMap;
import org.gms.service.VCoreEvents;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.gms.support.OfflineSkillContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.MockedStatic;

import java.awt.Point;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicLong;

import static org.gms.server.VSkillPattern.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class VSkillCastTest {
    private record Callback(long at, Runnable action) {}
    private final PriorityQueue<Callback> queue = new PriorityQueue<>(Comparator.comparingLong(Callback::at));
    private final Character owner = mock(Character.class);
    private final MapleMap field = mock(MapleMap.class);
    private final Item weapon = mock(Item.class);
    private final Item katara = mock(Item.class);
    private final TimerManager timer = mock(TimerManager.class);
    private final ScheduledFuture<?> task = mock(ScheduledFuture.class);
    private final AtomicLong time = new AtomicLong();
    private final AtomicLong hp = new AtomicLong(1_000_000_000);
    private final Monster mob = mock(Monster.class);
    private final Map<Integer, StatEffect> effects = new HashMap<>();
    private final List<byte[]> packets = new ArrayList<>();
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
            queue.add(new Callback(time.get() + (long) call.getArgument(1), call.getArgument(0)));
            return task;
        }).when(timer).schedule(any(Runnable.class), anyLong());
        Inventory equipped = mock(Inventory.class);
        when(owner.getInventory(InventoryType.EQUIPPED)).thenReturn(equipped);
        when(equipped.getItem((short) -11)).thenReturn(weapon);
        when(equipped.getItem((short) -10)).thenReturn(katara);
        when(katara.getItemId()).thenReturn(1342000);
        when(owner.getId()).thenReturn(1598);
        when(owner.getMap()).thenReturn(field);
        when(owner.isLoggedInWorld()).thenReturn(true);
        when(owner.isAlive()).thenReturn(true);
        when(owner.isFacingLeft()).thenReturn(true);
        when(owner.getPosition()).thenReturn(new Point(13, 21));
        when(owner.calculateMaxBaseDamage(anyInt())).thenReturn(1000);
        when(owner.calculateMaxBaseMagicDamage(anyInt())).thenReturn(1000);
        when(owner.computeEffectiveDamageCap()).thenReturn(20000L);
        when(field.getCharacterById(1598)).thenReturn(owner);
        when(mob.getStats()).thenReturn(mock(MonsterStats.class));
        when(mob.getPosition()).thenReturn(new Point(-90, 21));
        when(mob.isAlive()).thenReturn(true);
        when(mob.getObjectId()).thenReturn(789);
        when(mob.getHp()).thenAnswer(v -> hp.get());
        when(field.getMonsters()).thenReturn(List.of(mob));
        when(field.getMonsterByOid(789)).thenReturn(mob);
        when(field.damageMonster(eq(owner),eq(mob),anyLong())).thenAnswer(v -> {
            hp.addAndGet(-(long) v.getArgument(2));
            return true;
        });
        doAnswer(v -> {
            packets.add(v.<Packet>getArgument(1).getBytes());
            return null;
        }).when(field).broadcastMessage(eq(owner), any(Packet.class),eq(true));
    }

    @AfterEach
    void close() {
        try {
            VSkillCast.leave(owner);
        } finally {
            timers.close();
            special.close();
            skills.close();
        }
    }

    private StatEffect register(int id, int duration, int cooldown) {
        var skill = mock(Skill.class);
        var effect = mock(StatEffect.class);
        skills.when(() -> SkillFactory.getSkill(id)).thenReturn(skill);
        when(skill.getId()).thenReturn(id);
        when(skill.getMaxLevel()).thenReturn(30);
        when(skill.getEffect(30)).thenReturn(effect);
        when(effect.getSourceId()).thenReturn(id);
        when(effect.getMpCon()).thenReturn((short)1000);
        when(effect.canPayVSkillCost(owner)).thenReturn(true);
        when(effect.applyTo(owner)).thenReturn(true);
        when(effect.getDamage()).thenReturn(100);
        when(effect.getAttackCount()).thenReturn(2);
        when(effect.getMobCount()).thenReturn(8);
        when(effect.getDuration()).thenReturn(duration);
        when(effect.getCooldown()).thenReturn(cooldown);
        when(effect.getX()).thenReturn(120);
        effects.put(id, effect);
        return effect;
    }

    private StatEffect equip(VSkillPattern pattern) {
        when(owner.getJob()).thenReturn(pattern.job);
        when(owner.getSkillLevel(pattern.source())).thenReturn(30);
        int type = switch (pattern) {
            case SOUL, FIXED_SOUL, CROSS -> 130;
            case PUNCH -> 148;
            case ECLIPSE -> 140;
            case SPLIT -> 146;
            case CYCLONE -> 143;
            case TEMPEST, SONIC -> 133;
            case DIVINE, INFERNO, SNOW, VORTEX, SALAMANDER, ANGEL, PRAYER, ZODIAC -> 138;
            case OMEN, RAPID, SHADOW -> 147;
            case BARRAGE, TRIGGER -> 149;
        };
        when(weapon.getItemId()).thenReturn(type * 10000);
        if (pattern.child() != 0) register(pattern.child(), 0, 0);
        if (pattern.sword()) register(FIXED_SOUL.id, 120_000, 0);
        int duration = switch (pattern) {
            case CROSS -> 4000;
            case TEMPEST -> 2000;
            case BARRAGE -> 3000;
            case VORTEX, SOUL, FIXED_SOUL -> 20_000;
            case OMEN -> 12_000;
            case SNOW -> 30_000;
            case INFERNO -> 5000;
            case SPLIT -> 72000;
            case ECLIPSE -> 20000;
            case PRAYER, ANGEL -> 30000;
            case ZODIAC -> 10000;
            case SHADOW -> 45000;
            case SALAMANDER -> 40000;
            default -> -1000;
        };
        if (pattern == TRIGGER) {
            when(owner.getBuffedValue(org.gms.client.BuffStat.SOULARROW)).thenReturn(1);
        }
        var main = register(pattern.source(), duration,
                pattern == VORTEX || pattern.sword() ? 0 : pattern == DIVINE ? 2 : 60);
        if (pattern == TRIGGER) when(main.getBulletConsume()).thenReturn((short) 1);
        if (pattern == ANGEL) when(main.getAttackCount()).thenReturn(1250);
        return main;
    }

    private void advance(long until) {
        int guard = 0;
        // 有意执行所有已 cancel 的旧定时任务，模拟在途回调。
        while (!queue.isEmpty() && queue.peek().at() <= until) {
            assertTrue(++guard < 500);
            var call = queue.remove();
            time.set(call.at());
            call.action().run();
        }
        time.set(until);
    }

    private void use(VSkillPattern pattern) {
        VSkillCast.use(owner, pattern.id, 12345 + time.get(), time::get);
    }

    private static ByteBuffer bytes(byte[] data) {
        return ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
    }

    private long phases(int phase) {
        return packets.stream().filter(b -> b.length >= 23 && b[11] == phase).count();
    }

    @ParameterizedTest
    @EnumSource(VSkillPattern.class)
    void eachAllowedSkillPaysOnUseAndCancelsOnMapChange(VSkillPattern pattern) {
        var cost = equip(pattern);
        use(pattern);
        assertTrue(VSkillCast.handles(pattern.id));
        verify(cost).applyTo(owner);
        byte[] packet = packets.getFirst();
        assertEquals(23, packet.length);
        var buf = bytes(packet);
        assertEquals(SendOpcode.SKILL_EFFECT.getValue(), Short.toUnsignedInt(buf.getShort()));
        assertEquals(1598,buf.getInt());
        assertEquals(pattern.id,buf.getInt());
        assertEquals(30,buf.get());
        assertEquals(VSkillCast.START,buf.get());
        assertEquals(4,buf.get());
        assertEquals(1,buf.get());
        assertEquals(13,buf.getShort());
        assertEquals(21,buf.getShort());
        assertTrue(buf.getInt()>0);
        assertEquals(0,buf.get());
        VSkillCast.leave(owner);
        VSkillCast.leave(owner);
        long saved = hp.get();
        advance(125_000);
        assertEquals(saved,hp.get());
        assertArrayEquals(PacketCreator.skillCancel(owner,pattern.id).getBytes(), packets.getLast());
        if (pattern != VORTEX) verify(owner).addCooldown(eq(pattern.source()),eq(12345L),anyLong());
        else verify(owner,never()).addCooldown(anyInt(),anyLong(),anyLong());
    }

    @Test
    void skillCannotBeReenteredUsingHiddenIdsOrAnIncompatibleSetup() {
        var cost = equip(TEMPEST);
        for (int id : new int[]{400040006,400011069,400051071,400041060}) {
            assertTrue(VSkillCast.handles(id));
            VSkillCast.use(owner,id,0);
        }
        assertFalse(VSkillCast.handles(400011027));
        when(katara.getItemId()).thenReturn(1091000);
        use(TEMPEST);
        when(katara.getItemId()).thenReturn(1342000);
        when(owner.getJob()).thenReturn(Job.SHADOWER);
        use(TEMPEST);
        when(owner.getJob()).thenReturn(Job.BLADE_MASTER);
        when(owner.getSkillLevel(TEMPEST.id)).thenReturn(0);
        use(TEMPEST);
        when(owner.getSkillLevel(TEMPEST.id)).thenReturn(30);
        when(owner.hasDisease(Disease.SEAL)).thenReturn(true);
        use(TEMPEST);
        when(owner.hasDisease(Disease.SEAL)).thenReturn(false);
        when(owner.skillIsCooling(TEMPEST.id)).thenReturn(true);
        use(TEMPEST);
        when(owner.skillIsCooling(TEMPEST.id)).thenReturn(false);
        when(cost.canPayVSkillCost(owner)).thenReturn(false);
        use(TEMPEST);
        assertTrue(packets.isEmpty());
        verify(cost, never()).applyTo(owner);
    }

    @Test
    void soulRespondsToAttackOnlyAndSwitchRetainsOriginalStartAndManaPayment() {
        var cost = equip(SOUL);
        use(SOUL);
        advance(1500);
        assertEquals(0, phases(VSkillCast.WINDUP));
        VSkillCast.ownerAttacked(owner,1121008);
        VSkillCast.ownerAttacked(owner,1121008);
        assertEquals(1,phases(VSkillCast.WINDUP));
        advance(1769);
        assertEquals(0,phases(VSkillCast.ATTACK));
        advance(1770);
        assertEquals(1,phases(VSkillCast.ATTACK));
        var b = bytes(packets.getLast());
        assertEquals(27,b.capacity());
        assertEquals(1,b.get(22));
        assertEquals(-90,b.getShort(23));
        assertEquals(21,b.getShort(25));
        when(owner.skillIsCooling(SOUL.id)).thenReturn(true);
        use(FIXED_SOUL);
        assertEquals(120000-1770,bytes(packets.getLast()).getInt(18));
        when(owner.getPosition()).thenReturn(new Point(900,400));
        advance(3030);
        assertEquals(2,phases(VSkillCast.ATTACK));
        use(SOUL);
        assertEquals(20000-3030,bytes(packets.getLast()).getInt(18));
        verify(cost).applyTo(owner);
        verify(owner).addCooldown(SOUL.id,12345L,120000L);
        advance(20000);
        assertArrayEquals(PacketCreator.skillCancel(owner,SOUL.id).getBytes(), packets.getLast());
    }

    @Test
    void blizzardTestsSummonLimitsAndActualTargetsAgainAtImpact() {
        var cost=equip(SNOW);
        when(field.getFieldLimit()).thenReturn((int)FieldLimit.SUMMON.getValue());
        use(SNOW);
        verify(cost,never()).applyTo(owner);
        when(field.getFieldLimit()).thenReturn(0);
        use(SNOW);
        advance(810);
        assertEquals(1,phases(VSkillCast.WINDUP));
        when(mob.isBuffed(MonsterStatus.MAGIC_IMMUNITY)).thenReturn(true);
        advance(1170);
        assertEquals(0,phases(VSkillCast.ATTACK));
        when(mob.isBuffed(MonsterStatus.MAGIC_IMMUNITY)).thenReturn(false);
        advance(1980);
        assertEquals(1,phases(VSkillCast.ATTACK));
        when(owner.isAlive()).thenReturn(false);
        advance(34000);
        assertEquals(1,phases(VSkillCast.ATTACK));
    }

    @Test
    void omenDetonatesOnceAfter720msWithTwelveLinesAndNoDoubleCharge() {
        var cost = equip(OMEN);
        use(OMEN);
        advance(1530);
        assertEquals(1,phases(VSkillCast.ATTACK));
        assertEquals(1_000_000_000L - 13_000,hp.get());
        use(OMEN);
        use(OMEN);
        assertEquals(1,phases(VSkillCast.FINISH));
        advance(2249);
        assertEquals(1,phases(VSkillCast.FINISH));
        advance(2250);
        assertEquals(1_000_000_000L-13000-12*20000,hp.get());
        advance(30000);
        assertEquals(2,phases(VSkillCast.FINISH));
        verify(cost).applyTo(owner);
    }

    @Test
    void heldTempestChargesOncePerPulseAndStopsWhenOutOfMana() {
        var cost=equip(TEMPEST);
        use(TEMPEST);
        assertEquals(1,phases(VSkillCast.OPEN));
        assertEquals(50,VSkillCast.incoming(owner,100));
        advance(170);
        assertEquals(2,phases(VSkillCast.ATTACK));
        verify(cost,times(3)).applyTo(owner);
        when(cost.canPayVSkillCost(owner)).thenReturn(false);
        advance(220);
        assertEquals(100,VSkillCast.incoming(owner,100));
        verify(owner).addCooldown(TEMPEST.id,12565L,60000L);
        advance(5000);
        assertEquals(2,phases(VSkillCast.ATTACK));
    }

    @Test
    void crossExpandsAfterTransitionAndRejectsWrongRelease() {
        equip(CROSS);
        when(mob.getPosition()).thenReturn(new Point(-237,0));
        use(CROSS);
        VSkillCast.release(owner,SONIC.id);
        advance(2459);
        assertEquals(0,phases(VSkillCast.ATTACK));
        advance(2520);
        assertEquals(2,phases(VSkillCast.ATTACK));
        VSkillCast.release(owner,CROSS.id);
        advance(10000);
        assertEquals(2,phases(VSkillCast.ATTACK));
        verify(owner).addCooldown(CROSS.id,12345L,60000L);
    }

    @Test
    void cycloneReleaseExecutesEightImpactsDespitePhysicalImmunity() {
        equip(CYCLONE);
        when(mob.isBuffed(MonsterStatus.WEAPON_IMMUNITY)).thenReturn(true);
        use(CYCLONE);
        advance(180);
        VSkillCast.release(owner,CYCLONE.id);
        VSkillCast.release(owner,CYCLONE.id);
        advance(329);
        assertEquals(1,phases(VSkillCast.FINISH));
        advance(540);
        assertEquals(9,phases(VSkillCast.FINISH));
        assertEquals(0,phases(VSkillCast.ATTACK));
    }

    @Test
    void earlyPunchOnlyInvincibleDuringItsFinisherAndCanNeverRepeatIt() {
        equip(PUNCH);
        use(PUNCH);
        advance(300);
        assertEquals(50,VSkillCast.incoming(owner,100));
        use(PUNCH);
        use(PUNCH);
        assertEquals(0,VSkillCast.incoming(owner,100));
        advance(5000);
        assertEquals(100,VSkillCast.incoming(owner,100));
        assertEquals(15,phases(VSkillCast.FINISH));
        verify(owner).addCooldown(PUNCH.id,12645L,60000L);
    }

    @Test
    void perMobAndPerSkillBudgetsAreDistinct() {
        equip(BARRAGE);
        use(BARRAGE);
        advance(5000);
        assertEquals(20,phases(VSkillCast.ATTACK));
        packets.clear();
        equip(INFERNO);
        use(INFERNO);
        advance(11000);
        assertEquals(40,phases(VSkillCast.ATTACK));
        packets.clear();
        equip(VORTEX);
        use(VORTEX);
        advance(31000);
        assertEquals(49,phases(VSkillCast.ATTACK));
    }

    @Test
    void rapidRepressExtendsWithoutDuplicatingDamageOrReschedulingCooldown() {
        var cost=equip(RAPID);
        use(RAPID);
        advance(500);
        for (int i = 0; i < 7; i++) use(RAPID);
        assertEquals(4,phases(VSkillCast.EXTEND));
        assertEquals(2020,bytes(packets.getLast()).getInt(18));
        advance(2700);
        assertEquals(20,phases(VSkillCast.ATTACK));
        assertEquals(2,phases(VSkillCast.FINISH));
        verify(cost).applyTo(owner);
        verify(owner).addCooldown(RAPID.id,12345L+2520L,60000L);
    }

    @Test
    void divineLightHasFiveIndependentChargesAndRefillsOnlyEveryElevenSeconds() {
        var light=new VSkillLightCharges();
        for (int i=0;i<5;i++) assertTrue(light.consume(1,1000*i));
        assertFalse(light.consume(1,10000));
        assertEquals(5,light.available(2,10000));
        assertEquals(0,light.available(1,10999));
        assertEquals(1,light.available(1,11000));
        assertEquals(4,light.available(1,54999));
        assertEquals(5,light.available(1,55000));
    }

    @Test
    void timerFromOldSessionCannotStopReplacementOrApplyPendingImpact() {
        equip(SNOW);
        use(SNOW);
        advance(810);
        VSkillCast.leave(owner);
        use(SNOW);
        var old=mock(Character.class);
        when(old.getId()).thenReturn(1598);
        VSkillCast.leave(old);
        advance(1170);
        assertEquals(0,phases(VSkillCast.ATTACK));
        advance(1980);
        assertEquals(1,phases(VSkillCast.ATTACK));
    }
@Test
    void eclipseOnlyExplodesOnceAndHasStartAndFinishInvincibility() {
        equip(ECLIPSE);
        use(ECLIPSE);
        assertEquals(0,VSkillCast.incoming(owner,100));
        advance(3100);
        assertEquals(100,VSkillCast.incoming(owner,100));
        use(ECLIPSE);
        use(ECLIPSE);
        advance(5000);
        assertEquals(6,phases(VSkillCast.FINISH));
        assertEquals(0,VSkillCast.incoming(owner,100));
        advance(6101);
        assertEquals(100,VSkillCast.incoming(owner,100));
    }

    @Test
    void splitNeedsActualMarksmanTarget() {
        equip(SPLIT);
        use(SPLIT);
        VSkillCast.ownerAttacked(owner,1001005,Map.of(789,1));
        VSkillCast.ownerAttacked(owner,3221001,Map.of(999,1));
        assertEquals(0,phases(VSkillCast.ATTACK));
        VSkillCast.ownerAttacked(owner,3221007,Map.of(789,1));
        assertEquals(1,phases(VSkillCast.ATTACK));
        advance(72000);
        VSkillCast.ownerAttacked(owner,3221007,Map.of(789,1));
        assertEquals(1,phases(VSkillCast.ATTACK));
    }

    @Test
    void prayerAndAngelCanCoexistAndHolyMarkIsConsumedOnlyOnce() {
        equip(PRAYER);
        equip(ANGEL);
        var teammate = mock(Character.class);
        when(teammate.isAlive()).thenReturn(true);
        when(teammate.isLoggedInWorld()).thenReturn(true);
        when(teammate.getMap()).thenReturn(field);
        when(teammate.getPosition()).thenReturn(new Point(20,15));
        when(teammate.getCurrentMaxHp()).thenReturn(5000);
        when(teammate.getCurrentMaxMp()).thenReturn(3000);
        when(owner.getPartyId()).thenReturn(2);
        when(teammate.getPartyId()).thenReturn(2);
        when(owner.getPartyMembersOnSameMap()).thenReturn(List.of(owner,teammate));
        use(PRAYER);
        use(ANGEL);
        advance(5000);
        assertEquals(2,phases(VSkillCast.START));
        verify(teammate,times(2)).addMPHP(50,30);
        verify(teammate).addHP(800);
        var holy = org.gms.server.life.Element.HOLY;
        assertEquals(1.06*1.05*1.10,VSkillAuras.multiplier(teammate,mob,holy,true),0.001);
        assertEquals(1.06*1.05,VSkillAuras.multiplier(teammate,mob,holy,true),0.001);
        when(teammate.getPartyId()).thenReturn(9);
        assertEquals(1.0,VSkillAuras.multiplier(teammate,mob,holy,true));
    }

    @Test
    void zodiacAndVortexCountElementOnceAndNeutralAtEveryUse() {
        equip(ZODIAC);
        equip(VORTEX);
        use(ZODIAC);
        use(VORTEX);
        Skill elemental = mock(Skill.class);
        Skill plain = mock(Skill.class);
        skills.when(() -> SkillFactory.getSkill(22111000)).thenReturn(elemental);
        skills.when(() -> SkillFactory.getSkill(22121000)).thenReturn(plain);
        when(elemental.getElement()).thenReturn(org.gms.server.life.Element.FIRE);
        for (int i=0;i<30;i++) VSkillCast.ownerAttacked(owner,22111000);
        for (int i=0;i<21;i++) VSkillCast.ownerAttacked(owner,22121000);
        assertEquals(0,phases(VSkillCast.EXTEND));
        VSkillCast.ownerAttacked(owner,22121000);
        assertEquals(1,phases(VSkillCast.EXTEND));
        advance(1800);
        verify(owner).dptOnDamage(eq(ZODIAC.id),anyLong());
        verify(owner,atLeast(1)).dptOnDamage(eq(VORTEX.id),anyLong());
    }

    @Test
    void shadowSwapsServerPositionsAtMostThreeTimesAndOnlyReanchorsAfterDelay() {
        equip(SHADOW);
        use(SHADOW);
        when(owner.getPosition()).thenReturn(new Point(55,20));
        use(SHADOW);
        verify(field).movePlayer(owner,new Point(13,21));
        when(owner.getPosition()).thenReturn(new Point(13,21));
        use(SHADOW);
        when(owner.getPosition()).thenReturn(new Point(55,20));
        use(SHADOW);
        when(owner.getPosition()).thenReturn(new Point(13,21));
        use(SHADOW);
        verify(field,times(3)).movePlayer(eq(owner),any(Point.class));
        VSkillCast.use(owner,SHADOW.id,12345,time::get,true);
        assertEquals(1,phases(VSkillCast.START));
        advance(1500);
        VSkillCast.use(owner,SHADOW.id,13845,time::get,true);
        assertEquals(2,phases(VSkillCast.START));
    }

    @Test
    void salamanderRequiresManaPerBurstAndNeverExceedsTwelve() {
        equip(SALAMANDER);
        use(SALAMANDER);
        VSkillCast.ownerAttacked(owner,1211002);
        verify(owner,never()).applyHpMpChange(anyInt(),anyInt(),anyInt());
        when(owner.getMp()).thenReturn(500);
        when(owner.applyHpMpChange(0,0,-100)).thenReturn(true);
        VSkillCast.ownerAttacked(owner,1211002);
        VSkillCast.ownerAttacked(owner,1211002);
        advance(6000);
        verify(owner).applyHpMpChange(0,0,-100);
        assertEquals(12,phases(VSkillCast.ATTACK));
    }

    @Test
    void deathTriggerBouncesAtMostSevenTimesAndStopsIfOutOfBullets() {
        var cost=equip(TRIGGER);
        when(owner.getBuffedValue(org.gms.client.BuffStat.SOULARROW)).thenReturn(null);
        when(owner.getBuffedValue(org.gms.client.BuffStat.SHADOW_CLAW)).thenReturn(null);
        var inventory = mock(Inventory.class);
        when(owner.getInventory(InventoryType.USE)).thenReturn(inventory);
        use(TRIGGER);
        verify(cost,never()).applyTo(owner);
        when(owner.getBuffedValue(org.gms.client.BuffStat.SOULARROW)).thenReturn(1);
        use(TRIGGER);
        advance(4000);
        assertEquals(7,phases(VSkillCast.ATTACK));
    }

    @Test
    void rawElementsAreAppliedOnceBeforePerLineCapsAndOneIndependentBonus() {
        equip(SNOW);
        try (var serviceFactory = mockStatic(org.gms.combat.element.ElementalEnchantService.class)) {
            var service = mock(org.gms.combat.element.ElementalEnchantService.class);
            serviceFactory.when(org.gms.combat.element.ElementalEnchantService::getInstance).thenReturn(service);
            var snapshot = org.gms.combat.element.ElementalSnapshot.builder().activeElem((byte)1).build();
            when(service.getSnapshot(owner)).thenReturn(snapshot);
            when(mob.getElementalEffectiveness(org.gms.server.life.Element.ICE))
                    .thenReturn(org.gms.server.life.ElementalEffectiveness.WEAK);
            use(SNOW);
            advance(1170);
            verify(field).damageMonster(owner,mob,3000);
            verify(field).damageMonster(owner,mob,300);
            verify(field,times(2)).damageMonster(eq(owner),eq(mob),anyLong());
        }
    }

}
