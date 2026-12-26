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
            case SOUL, FIXED_SOUL, CROSS, ILLUSION -> 130;
            case PUNCH, SERPENT -> 148;
            case ECLIPSE, COSMOS -> 140;
            case SPHERE -> 145;
            case SPLIT, BOLT -> 146;
            case MAHA -> 144;
            case CYCLONE, SPEAR -> 143;
            case TEMPEST, SONIC, TORNADO, BLADES -> 133;
            case DIVINE, INFERNO, SNOW, VORTEX, SALAMANDER, ANGEL, PRAYER, ZODIAC, ORBITAL, ELEMENTAL, CHAIN -> 138;
            case OMEN, RAPID, SHADOW, SHURIKEN -> 147;
            case BARRAGE, TRIGGER, NAUTILUS -> 149;
            case SUPER_CANNON, BARREL_MONKEYS, CANNON_BALL, ICBM, POOL_MAKER -> 153;
        };
        when(weapon.getItemId()).thenReturn(type * 10000);
        if (pattern == ELEMENTAL) for (int child = 400021013; child <= 400021015; child++) register(child, 0, 0);
        if (pattern.primary() != 0) register(pattern.primary(), 0, 0);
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
        if (pattern == TRIGGER || pattern == NAUTILUS || pattern == SHURIKEN) {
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
        assertEquals(pattern.flight() ? 27 : 23, packet.length);
        var buf = bytes(packet);
        assertEquals(SendOpcode.SKILL_EFFECT.getValue(), Short.toUnsignedInt(buf.getShort()));
        assertEquals(1598,buf.getInt());
        assertEquals(pattern.id,buf.getInt());
        assertEquals(30,buf.get());
        assertEquals(VSkillCast.START,buf.get());
        assertEquals(4,buf.get());
        assertEquals(1,buf.get());
        Point anchor = pattern.flight() ? new VSkillFlight(pattern, owner.getPosition(), true, 0, 0).position()
                : owner.getPosition();
        assertEquals(anchor.x,buf.getShort());
        assertEquals(anchor.y,buf.getShort());
        assertTrue(buf.getInt()>0);
        assertEquals(pattern.flight() ? 1 : 0,buf.get());
        VSkillCast.leave(owner);
        VSkillCast.leave(owner);
        long saved = hp.get();
        advance(125_000);
        assertEquals(saved,hp.get());
        assertArrayEquals(PacketCreator.skillCancel(owner,pattern.id).getBytes(), packets.getLast());
        if (pattern != VORTEX && pattern != SERPENT) verify(owner).addCooldown(eq(pattern.source()),eq(12345L),anyLong());
        else verify(owner,never()).addCooldown(anyInt(),anyLong(),anyLong());
    }

    @Test
    void skillCannotBeReenteredUsingHiddenIdsOrAnIncompatibleSetup() {
        var cost = equip(TEMPEST);
        for (int id : new int[]{400040006,400011069,400051071,400041060,400011125,400011126,400051049,400051050,400041043}) {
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

    @Test
    void spearSweepsPastAMobThenPiercesItNineTimesWithoutRequiringPositionOverlap() {
        equip(SPEAR);
        when(mob.getPosition()).thenReturn(new Point(-490, -42));
        use(SPEAR);
        assertEquals(90, VSkillCast.incoming(owner, 100));
        advance(600);
        assertEquals(0, phases(VSkillCast.ATTACK));
        assertEquals(90, VSkillCast.incoming(owner, 100));
        advance(690);
        assertEquals(1, phases(VSkillCast.ATTACK));
        assertEquals(100, VSkillCast.incoming(owner, 100));
        when(mob.getPosition()).thenReturn(new Point(80, 21));
        advance(2000);
        assertEquals(9, phases(VSkillCast.ATTACK));
    }

    @Test
    void diagonalSpearUsesServerOriginMirrorsAndRejectsInvalidDirection() {
        var main = equip(SPEAR);
        when(owner.isFacingLeft()).thenReturn(false);
        VSkillCast.use(owner, SPEAR.id, 0, time::get, 27);
        verify(main, never()).applyTo(owner);
        VSkillCast.use(owner, SPEAR.id, 0, time::get, -1);
        var buf = bytes(packets.getFirst());
        assertEquals(18, buf.getShort(14));
        assertEquals(-42, buf.getShort(16));
        assertEquals(725, buf.getShort(23));
        assertEquals(-749, buf.getShort(25));
        when(mob.getPosition()).thenReturn(new Point(725, -749));
        advance(1600);
        assertEquals(9, phases(VSkillCast.ATTACK));
    }

    @Test
    void throwingStarCanFreezeOnlyOnceAndAlwaysLingersAtEnd() {
        var cost = equip(SHURIKEN);
        use(SHURIKEN);
        advance(689);
        use(SHURIKEN);
        assertEquals(0, transitions());
        advance(690);
        use(SHURIKEN);
        assertEquals(1, transitions());
        var buf = bytes(packets.getLast());
        assertEquals(-342,buf.getShort(14));
        assertEquals(2000,buf.getInt(18));
        when(mob.getPosition()).thenReturn(new Point(-342, -37));
        advance(1210);
        assertEquals(2, stageImpacts());
        use(SHURIKEN);
        verify(cost).applyTo(owner);
        advance(2690);
        assertEquals(1, transitions());
        assertArrayEquals(PacketCreator.skillCancel(owner,SHURIKEN.id).getBytes(), packets.getLast());
        use(SHURIKEN);
        advance(3890);
        assertEquals(2, transitions());
        assertEquals(-767,bytes(packets.getLast()).getShort(14));
    }

    @Test
    void missingAmmoDoesNotConsumeManaOrSchedulePackets() {
        for (var pattern : new VSkillPattern[]{SHURIKEN, NAUTILUS}) {
            var main = equip(pattern);
            when(owner.getBuffedValue(org.gms.client.BuffStat.SOULARROW)).thenReturn(null);
            when(owner.getBuffedValue(org.gms.client.BuffStat.SHADOW_CLAW)).thenReturn(null);
            when(owner.getInventory(InventoryType.USE)).thenReturn(mock(Inventory.class));
            use(pattern);
            verify(main, never()).applyTo(owner);
        }
        assertTrue(queue.isEmpty());
        assertTrue(packets.isEmpty());
    }

    @Test
    void windSphereSlowsOnlyUponBossImpactAndLimitsOneMobToFifteenHits() {
        equip(SPHERE);
        when(mob.isBoss()).thenReturn(true);
        when(mob.getPosition()).thenReturn(new Point(-270, -10));
        use(SPHERE);
        advance(720);
        assertEquals(-179, bytes(packets.getLast()).getShort(14));
        advance(24_000);
        assertEquals(15, successfulTargets());
        assertTrue(phases(VSkillCast.ATTACK) > 15);
    }

    @Test
    void directionalFireReturnsToMovingOwnerAndCapsAtTwoContacts() {
        equip(ORBITAL);
        when(mob.getPosition()).thenReturn(new Point(-137, 290));
        VSkillCast.use(owner, ORBITAL.id, 0, time::get, 1);
        var buf = bytes(packets.getFirst());
        assertEquals(-137, buf.getShort(23));
        assertEquals(546, buf.getShort(25));
        advance(1250);
        assertEquals(1, transitions());
        assertEquals(1, successfulTargets());
        when(owner.getPosition()).thenReturn(new Point(-137, -4));
        advance(2900);
        assertEquals(2, successfulTargets());
        assertEquals(1, stageImpacts());
        assertTrue(queue.isEmpty());
    }

    @Test
    void bladesAndCosmosUseDifferentCadencesAndCanFollowOwner() {
        equip(BLADES);
        use(BLADES);
        advance(179);
        assertEquals(0, phases(VSkillCast.ATTACK));
        advance(900);
        assertEquals(5, phases(VSkillCast.ATTACK));
        advance(2000);
        equip(COSMOS);
        use(COSMOS);
        when(owner.getPosition()).thenReturn(new Point(600, 21));
        advance(2450);
        assertEquals(5, phases(VSkillCast.ATTACK));
        when(owner.getPosition()).thenReturn(new Point(13, 21));
        advance(17_000);
        assertEquals(37, phases(VSkillCast.ATTACK));
    }

    @Test
    void heroAndCorsairUseEachNativeChildAtItsOwnTimeOnly() {
        equip(ILLUSION);
        use(ILLUSION);
        advance(1319);
        assertEquals(0, phases(VSkillCast.ATTACK));
        advance(2789);
        assertEquals(12, phases(VSkillCast.ATTACK));
        assertEquals(0, transitions());
        advance(3001);
        verify(owner, times(12)).dptOnDamage(eq(400011125),anyLong());
        verify(owner, times(5)).dptOnDamage(eq(400011126),anyLong());
        assertEquals(1, transitions());
        equip(NAUTILUS);
        use(NAUTILUS);
        assertEquals(0, VSkillCast.incoming(owner, 100));
        advance(6420);
        assertEquals(100, VSkillCast.incoming(owner, 100));
        assertEquals(19, phases(VSkillCast.ATTACK));
        assertEquals(5, stageImpacts());
        advance(10_000);
        verify(owner, times(7)).dptOnDamage(eq(400051049),anyLong());
        verify(owner, times(36)).dptOnDamage(eq(400051050),anyLong());
        assertEquals(41, stageImpacts());
        assertEquals(2, transitions());
    }

    @Test
    void tornadoDistinguishesBodyStrikeFromCappedProjectile() {
        equip(TORNADO);
        when(mob.getPosition()).thenReturn(new Point(-80, 21));
        use(TORNADO);
        advance(419);
        assertEquals(0, phases(VSkillCast.ATTACK));
        advance(420);
        assertEquals(1, phases(VSkillCast.ATTACK));
        assertEquals(1, stageImpacts());
        assertEquals(1, transitions());
        when(mob.getPosition()).thenAnswer(c -> new Point(13 - (int) Math.max(0, time.get() - 720), 21));
        advance(1400);
        verify(owner).dptOnDamage(eq(400041042),anyLong());
        verify(owner, times(6)).dptOnDamage(eq(400041043),anyLong());
        assertEquals(6, stageImpacts());
    }

    @Test
    void serpentRenewsAfterSixtySecondsAndChargesOnlyLandedAttacks() {
        var main = equip(SERPENT);
        use(SERPENT);
        when(mob.isBoss()).thenReturn(true);
        advance(60_240);
        assertEquals(251, phases(VSkillCast.ATTACK));
        use(SERPENT);
        verify(main).applyTo(owner);
        verify(owner).addCooldown(SERPENT.id, 72_585L, 5760L);
        advance(61_000);
        assertEquals(251, phases(VSkillCast.ATTACK));
    }

    @Test
    void serpentChargeAndKillDiscountsCannotCreateNegativeCooldown() {
        var state = new VSkillSerpent(0, 60);
        for (int i = 0; i < 99; i++) assertFalse(state.consume(0, false, 0));
        assertTrue(state.consume(0, false, 40));
        assertEquals(50_000, state.remainingCooldown(0));
        state.update(50_000);
        assertEquals(0, state.remainingCooldown(50_000));
        for (int i = 0; i < 299; i++) assertFalse(state.consume(50_000, true, 0));
        assertTrue(state.consume(50_000, true, 0));
    }

    private long successfulTargets() {
        return packets.stream().filter(b -> b.length >= 27 && b[11] == VSkillCast.ATTACK && b[22] > 0).count()
                + stageImpacts();
    }

    private long stageImpacts() {
        return packets.stream().filter(b -> b.length >= 27 && b[11] == VSkillCast.STAGE && b[22] > 0).count();
    }

    private long transitions() {
        return packets.stream().filter(b -> b.length == 23 && b[11] == VSkillCast.STAGE && b[22] == 0).count();
    }

    @Test
    void counterAndImmunityCanCoexistWithoutReflectingExemptSwings() {
        var counter = mock(org.gms.server.life.MobSkill.class);
        when(counter.getType()).thenReturn(org.gms.server.life.MobSkillType.PHYSICAL_AND_MAGIC_COUNTER);
        when(counter.getX()).thenReturn(400);
        var active = mock(org.gms.client.status.MonsterStatusEffect.class);
        when(active.getMobSkill()).thenReturn(counter);
        when(mob.getStati(MonsterStatus.WEAPON_REFLECT)).thenReturn(active);
        when(mob.isBuffed(MonsterStatus.WEAPON_REFLECT)).thenReturn(true);
        when(mob.isBuffed(MonsterStatus.WEAPON_IMMUNITY)).thenReturn(true);
        equip(BLADES);
        use(BLADES);
        advance(180);
        verify(owner).addHP(-400);
        assertEquals(0, phases(VSkillCast.ATTACK));
        VSkillCast.leave(owner);
        equip(MAHA);
        use(MAHA);
        advance(1000);
        verify(owner).addHP(-400);
        assertEquals(4, phases(VSkillCast.ATTACK));
    }

    @Test
    void boltHitsSameMonsterExactly390msLaterEvenIfMoved() {
        equip(BOLT);
        when(mob.getPosition()).thenReturn(new Point(-1140, 21));
        use(BOLT);
        advance(300);
        assertEquals(0, phases(VSkillCast.ATTACK));
        advance(400);
        assertEquals(1, phases(VSkillCast.ATTACK));
        when(mob.getPosition()).thenReturn(new Point(340, 21));
        advance(789);
        assertEquals(1, phases(VSkillCast.ATTACK));
        advance(790);
        assertEquals(2, phases(VSkillCast.ATTACK));
        advance(2000);
        assertEquals(2, phases(VSkillCast.ATTACK));
    }

    @Test
    void mahaUsesFourNativeImpactsAndNormalStanceCooldown() {
        var cost = equip(MAHA);
        when(cost.getCooldown()).thenReturn(20);
        use(MAHA);
        verify(owner).addCooldown(MAHA.id, 12345L, 10000L);
        advance(119);
        assertEquals(1, phases(VSkillCast.ATTACK));
        advance(269);
        assertEquals(2, phases(VSkillCast.ATTACK));
        advance(419);
        assertEquals(3, phases(VSkillCast.ATTACK));
        advance(420);
        assertEquals(4, phases(VSkillCast.ATTACK));
    }

    @Test
    void elementalBurstRejectsUnloadedChildrenAndOnlyStacksLandedWaves() {
        var cost = equip(ELEMENTAL);
        when(owner.getJob()).thenReturn(Job.EVAN9);
        when(effects.get(400021014).getAttackCount()).thenReturn(0);
        use(ELEMENTAL);
        verify(cost,never()).applyTo(owner);
        when(effects.get(400021014).getAttackCount()).thenReturn(8);
        for (int id = 400021013; id <= 400021015; id++) assertTrue(VSkillCast.handles(id));
        use(ELEMENTAL);
        advance(659);
        assertEquals(1, phases(VSkillCast.ATTACK));
        when(mob.getPosition()).thenReturn(new Point(90, 21));
        advance(660);
        assertEquals(1, phases(6));
        assertEquals(0, bytes(packets.getLast()).get(22));
        when(mob.getPosition()).thenReturn(new Point(-90, 21));
        advance(1230);
        assertEquals(1, phases(7));
        advance(2070);
        assertEquals(1, phases(8));
        assertEquals(1.15, VSkillAuras.multiplier(owner, mob, org.gms.server.life.Element.NEUTRAL, true), 1e-6);
        VSkillCast.leave(owner);
        assertEquals(1.0, VSkillAuras.multiplier(owner, mob, org.gms.server.life.Element.NEUTRAL, true), 1e-6);
    }

    @Test
    void poisonSpreadsToExactlyOneTargetFromCrystalAndNeverDoubleCasts() {
        var cost = equip(CHAIN);
        when(cost.getMobCount()).thenReturn(2);
        assertTrue(VSkillCast.handles(400021102));
        assertTrue(VSkillCast.handles(400021103));
        use(CHAIN);
        advance(539);
        assertEquals(0, phases(1));
        advance(540);
        assertEquals(1, phases(1));
        assertEquals(1, phases(7));
        advance(2339);
        assertEquals(0, phases(6));
        advance(2340);
        assertEquals(1, phases(6));
        assertEquals(1, phases(8));
        var neighbor = mock(Monster.class);
        when(neighbor.getObjectId()).thenReturn(811);
        when(neighbor.getStats()).thenReturn(mock(MonsterStats.class));
        when(neighbor.isAlive()).thenReturn(true);
        when(neighbor.getHp()).thenReturn(500_000L);
        when(neighbor.getPosition()).thenReturn(new Point(-20, 21));
        when(field.getMonsterByOid(811)).thenReturn(neighbor);
        when(field.getMonsters()).thenReturn(List.of(mob,neighbor));
        advance(2430);
        assertEquals(2, phases(8));
        assertEquals(1, bytes(packets.getLast()).get(22));
        use(CHAIN);
        verify(cost).applyTo(owner);
        VSkillCast.leave(owner);
        advance(6000);
        assertEquals(1, phases(6));
    }

    @Test
    void poisonRechecksLostTargetBeforeExplosionAndOneVictimCannotExceedNineExplosions() {
        equip(CHAIN);
        use(CHAIN);
        advance(540);
        when(field.getMonsterByOid(789)).thenReturn(null);
        advance(630);
        assertEquals(1, phases(8));
        advance(6000);
        assertTrue(queue.isEmpty());
        when(field.getMonsterByOid(789)).thenReturn(mob);
        use(CHAIN);
        advance(26_000);
        assertEquals(9, phases(6));
        assertTrue(queue.isEmpty());
    }

    @Test
    void congestedSchedulerDoesNotReplayAnExpiredCombatBurst() {
        equip(ILLUSION);
        use(ILLUSION);
        time.set(2800);
        queue.remove().action().run();
        assertEquals(1, phases(1));
        assertEquals(2820, queue.element().at());
        advance(3001);
        assertEquals(1, phases(1));
        assertEquals(1, transitions());
        assertEquals(4, stageImpacts());
    }

    @Test
    void leavingMapInvalidatesMarksEvenOnImmediateReturn() {
        VSkillAuras.mark(owner, mob);
        VSkillCast.leave(owner);
        assertEquals(1.0, VSkillAuras.multiplier(owner, mob,org.gms.server.life.Element.HOLY, true), 1e-6);
    }

    @Test
    void boltStillReachesContactedTargetOnceWhenOnlyFinalCallbackIsLate() {
        equip(BOLT);
        when(mob.getPosition()).thenReturn(new Point(-1140, 21));
        use(BOLT);
        advance(450);
        assertEquals(1, phases(1));
        when(mob.getPosition()).thenReturn(new Point(600, 21));
        time.set(930);
        queue.remove().action().run();
        advance(1200);
        assertEquals(2, phases(1));
        assertTrue(queue.isEmpty());
    }

    @Test
    void missedElementalFinalStillRewardsEarlierHitsWithoutReplayingWaves() {
        equip(ELEMENTAL);
        use(ELEMENTAL);
        advance(1230);
        time.set(2300);
        queue.remove().action().run();
        assertEquals(0, phases(8));
        assertTrue(queue.isEmpty());
        assertEquals(1.15, VSkillAuras.multiplier(owner, mob, org.gms.server.life.Element.NEUTRAL, true), 1e-6);
    }

    @ParameterizedTest
    @EnumSource(value = VSkillPattern.class, names = {"SUPER_CANNON", "BARREL_MONKEYS"})
    void cannonBurstsRequireBothTemplatesPayOnceAndRetainExactTimelines(VSkillPattern pattern) {
        var cost = equip(pattern);
        var child = effects.get(pattern.child());
        when(child.getAttackCount()).thenReturn(0);
        use(pattern);
        verify(cost, never()).applyTo(owner);
        when(child.getAttackCount()).thenReturn(pattern == SUPER_CANNON ? 5 : 15);
        use(pattern);
        verify(cost).applyTo(owner);
        assertEquals(1, phases(VSkillCast.START));
        int last = pattern == SUPER_CANNON ? 7110 : 3420;
        assertEquals(last + 1, pattern.lifetime(cost, 0));
        advance(pattern.prepare - 1);
        assertEquals(0, phases(VSkillCast.ATTACK));
        advance(CannonBurst.protectedMillis(pattern) - 1);
        assertEquals(0, VSkillCast.incoming(owner, 100));
        advance(CannonBurst.protectedMillis(pattern));
        assertEquals(100, VSkillCast.incoming(owner, 100));
        advance(last);
        assertEquals(pattern == SUPER_CANNON ? 68 : 6, phases(VSkillCast.ATTACK));
        assertEquals(pattern == SUPER_CANNON ? 52 : 22, stageImpacts());
        assertEquals(1, transitions());
        advance(last + 1);
        assertEquals(1, phases(VSkillCast.FINISH));
        assertTrue(queue.isEmpty());
        assertTrue(VSkillCast.handles(pattern.child()));
        assertNull(VSkillPattern.of(pattern.child()));
    }

    @Test
    void cannonMissileUsesForwardRectangleWithOnePrimaryExplosion() {
        equip(ICBM);
        when(mob.getPosition()).thenReturn(new Point(-300, 21));
        use(ICBM);
        advance(999);
        assertEquals(0, phases(VSkillCast.ATTACK));
        advance(1001);
        assertEquals(1, phases(VSkillCast.ATTACK));
        assertEquals(1, phases(VSkillCast.FINISH));
        assertTrue(queue.isEmpty());
    }

    @Test
    void bombardmentFollowsOwnerAndSkipsHangingOrMissingGroundWithoutReplaying() {
        equip(POOL_MAKER);
        use(POOL_MAKER);
        assertEquals(1.30, VSkillAuras.multiplier(owner, mob, org.gms.server.life.Element.NEUTRAL, false), 1e-6);
        advance(1320);
        assertEquals(0, phases(VSkillCast.ATTACK));
        when(field.getPointBelow(any(Point.class))).thenReturn(new Point(-90, 21));
        when(owner.getStance()).thenReturn(15);
        advance(1680);
        assertEquals(0, phases(VSkillCast.ATTACK));
        when(owner.getStance()).thenReturn(0);
        advance(8161);
        assertEquals(18, phases(VSkillCast.ATTACK));
        assertEquals(1, phases(VSkillCast.FINISH));
        VSkillCast.leave(owner);
        assertEquals(1.0, VSkillAuras.multiplier(owner, mob, org.gms.server.life.Element.NEUTRAL, false), 1e-6);
    }

    @Test
    void cannonBallMirrorsAndSweepsTheWholePathWithTheSameLimitPerTarget() {
        for (int sign : new int[]{-1, 1}) {
            var ball = new VSkillFlight(CANNON_BALL, new Point(), sign < 0, 0, 0);
            assertEquals(new Point(sign * 180, -75), ball.position());
            assertEquals(List.of(new Point(sign * 1480, -75)), ball.destination());
            ball.advance(720, new Point());
            assertTrue(ball.overlaps(new Point(sign * 180, -75)));
            assertFalse(ball.overlaps(new Point(sign * 180, 46)));
            ball.advance(10470, new Point());
            assertEquals(new Point(sign * 830, -75), ball.position());
            assertFalse(ball.done());
            ball.advance(20220, new Point());
            assertTrue(ball.done());
            assertTrue(ball.overlaps(new Point(sign * 1250, -75)));
        }
        assertEquals(25, CANNON_BALL.perMobLimit(false));
        assertEquals(20221, CANNON_BALL.lifetime(null, 0));
    }

    @Test
    void cannonAmmunitionRecoversOneRoundAtATimePerCharacter() {
        var stock = new CannonAmmunition(2, 30_000);
        assertTrue(stock.consume(123, 0));
        assertTrue(stock.consume(123, 500));
        assertFalse(stock.consume(123, 600));
        assertTrue(stock.consume(321, 600));
        assertEquals(1, stock.waitMillis(123, 29_999));
        assertTrue(stock.consume(123, 30_000));
        assertFalse(stock.consume(123, 30_500));
        assertEquals(0, stock.waitMillis(123, 60_000));
    }

    @Test
    void cannonBonusesAndRangeUseParentAtBothStages() {
        assertEquals(0, CannonBurst.ignoreDefense(SUPER_CANNON, 9));
        assertEquals(20, CannonBurst.ignoreDefense(SUPER_CANNON, 10));
        assertEquals(50, CannonBurst.ignoreDefense(SUPER_CANNON, 30));
        assertEquals(20, CannonBurst.bossDamage(SUPER_CANNON, 20));
        assertEquals(100, CannonBurst.ignoreDefense(BARREL_MONKEYS, 30));
        assertEquals(60, CannonBurst.bossDamage(BARREL_MONKEYS, 30));
        for (var pattern : List.of(SUPER_CANNON, BARREL_MONKEYS)) {
            assertTrue(pattern.contains(new Point(), new Point(1199, -799), true, VSkillCast.ATTACK, false));
            assertFalse(pattern.contains(new Point(), new Point(1201, 0), false, VSkillCast.STAGE, false));
        }
    }

    @Test
    void lateObserverReceivesSecondStageIdentityOnEveryImpactAfterTheTransition() {
        equip(NAUTILUS);
        use(NAUTILUS);
        advance(3420);
        packets.clear();
        advance(6921);
        assertEquals(35, stageImpacts());
        assertEquals(0, transitions());
        assertEquals(0, phases(VSkillCast.ATTACK));
    }
}
