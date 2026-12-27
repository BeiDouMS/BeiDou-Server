package org.gms.server;

import org.gms.client.BuffStat;
import org.gms.client.Character;
import org.gms.client.Disease;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.status.MonsterStatus;
import org.gms.combat.stat.CombatStatProfile;
import org.gms.constants.skills.NightWalker;
import org.gms.model.pojo.SkillEntry;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.Packet;
import org.gms.server.life.Element;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterHit;
import org.gms.server.life.MonsterStats;
import org.gms.server.maps.FieldLimit;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineHitFeedback;
import org.gms.service.VCoreEvents;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.gms.support.OfflineSkillContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.awt.Point;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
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
        OfflineHitFeedback.install(field);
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
        when(field.hitMonster(eq(owner),eq(mob),anyLong())).thenAnswer(v -> {
            long actual = Math.min(hp.get(), (long) v.getArgument(2));
            if (actual <= 0) return MonsterHit.NONE;
            return MonsterHit.applied(actual, hp.addAndGet(-actual) == 0);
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
        if (pattern == SUPER_CANNON || pattern == BARREL_MONKEYS) {
            var granted = SkillFactory.getSkill(pattern.source());
            when(owner.getEditableSkills()).thenReturn(Map.of(granted, new SkillEntry((byte) 30, 30, -1)));
        }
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
    void rapidOnlyAddsShadowSpearPointsToRepeatingHitsWhileTheSpearIsActive() {
        equipRule(VSkillRule.SPEAR);
        equip(RAPID);
        use(RAPID);
        advance(120);
        long previous = hp.get();
        assertEquals(2_000L, 1_000_000_000L - previous);

        castRule(VSkillRule.SPEAR);
        advance(240);
        // The fixture has a 100% two-line throw. At rank 30, u2 adds 300 points per line.
        assertEquals(8_000L, previous - hp.get());
        when(owner.getSkillLevel(VSkillRule.SPEAR.id)).thenReturn(0);
        previous = hp.get();
        advance(360);
        assertEquals(2_000L, previous - hp.get());
        when(owner.getSkillLevel(VSkillRule.SPEAR.id)).thenReturn(30);
        advance(1320);
        assertTrue(events(VSkillRule.SPEAR, 1).isEmpty());
        previous = hp.get();
        advance(1500);
        // Only the giant throwing star (400041060) can produce a separate two-line shadow spear.
        assertEquals(2_000L + 19_800L, previous - hp.get());
        assertEquals(1, events(VSkillRule.SPEAR, 1).size());
        assertEquals(11, phases(VSkillCast.ATTACK));
        assertTrue(events(VSkillRule.SPEAR, 6).isEmpty());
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
            verify(field).hitMonster(owner,mob,3000);
            verify(field).hitMonster(owner,mob,300);
            verify(field,times(2)).hitMonster(eq(owner),eq(mob),anyLong());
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
    void elementalKeepsDistinctChildrenWhenAFrameOrTheQueueStalls() {
        equip(ELEMENTAL);
        use(ELEMENTAL);
        time.set(1500);
        queue.remove().action().run();
        assertEquals(1, phases(VSkillCast.ATTACK));
        assertEquals(0, phases(6));
        time.set(2451);
        use(ELEMENTAL);
        queue.remove().action().run();
        advance(2600);
        for (int phase : new int[]{VSkillCast.ATTACK, 6, 7, 8}) assertEquals(1, phases(phase));
    }

    @Test
    void unityStrikesOnlyWhilePartnerStillSharesParty() {
        equipRule(VSkillRule.UNITY);
        var ally = mock(Character.class);
        when(ally.isAlive()).thenReturn(true);
        when(ally.isLoggedInWorld()).thenReturn(true);
        when(ally.getMap()).thenReturn(field);
        when(ally.getPosition()).thenReturn(new Point(20, 15));
        when(ally.getJob()).thenReturn(Job.HERO);
        when(ally.getId()).thenReturn(602);
        when(field.getCharacterById(602)).thenReturn(ally);
        when(owner.getPartyId()).thenReturn(2);
        when(ally.getPartyId()).thenReturn(2);
        when(owner.getPartyMembersOnSameMap()).thenReturn(List.of(owner, ally));
        learn(1221009, 20);
        castRule(VSkillRule.UNITY);
        assertEquals(1, phases(6));
        VSkillCast.ownerAttacked(owner, 1221009, Map.of(789, 1));
        assertEquals(1, phases(1));
        when(ally.getPartyId()).thenReturn(9);
        VSkillCast.ownerAttacked(owner, 1221009, Map.of(789, 1));
        assertEquals(1, phases(1));
    }

    @Test
    void nightWalkerReplicatesLevelTwentyTripleThrow() {
        equipRule(VSkillRule.SERVANT);
        learn(NightWalker.TRIPLE_THROW, 20);
        when(SkillFactory.getSkill(NightWalker.TRIPLE_THROW).getMaxLevel()).thenReturn(20);
        castRule(VSkillRule.SERVANT);
        VSkillCast.ownerAttacked(owner, NightWalker.TRIPLE_THROW, Map.of(789, 3));
        assertEquals(1, phases(1));
        VSkillCast.ownerAttacked(owner, NightWalker.FLASH_JUMP, Map.of(789, 3));
        assertEquals(1, phases(1));
    }

    @Test
    void nightWalkerUsesLocalThrowingIdsAndSkipsFlashJump() {
        assertTrue(VSkillSeries.throwing(NightWalker.LUCKY_SEVEN));
        // XY 083 Skill/1411.img contains the active Triple Throw at 14111005.
        assertEquals(14111005, NightWalker.TRIPLE_THROW);
        assertTrue(VSkillSeries.throwing(14111005));
        assertFalse(VSkillSeries.throwing(14110005));
        assertFalse(VSkillSeries.throwing(NightWalker.FLASH_JUMP));
    }

    @Test
    void elementalDoesNotRestartAfterTheReceiveWindow() {
        equip(ELEMENTAL);
        use(ELEMENTAL);
        time.set(5071);
        queue.remove().action().run();
        advance(6000);
        for (int phase : new int[]{VSkillCast.ATTACK, 6, 7, 8}) assertEquals(0, phases(phase));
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
    void lateElementalFinalWithinGraceIsPaidOnce() {
        equip(ELEMENTAL);
        use(ELEMENTAL);
        advance(1230);
        time.set(2300);
        queue.remove().action().run();
        advance(2600);
        assertEquals(1, phases(8));
        assertTrue(queue.isEmpty());
        assertEquals(1.20, VSkillAuras.multiplier(owner, mob, org.gms.server.life.Element.NEUTRAL, true), 1e-6);
    }

    @Test
    void missedElementalFinalStillRewardsEarlierHitsWithoutReplayingWaves() {
        equip(ELEMENTAL);
        use(ELEMENTAL);
        advance(1230);
        time.set(5071);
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

    private StatEffect equipRule(VSkillRule rule) {
        when(owner.getJob()).thenReturn(rule.job);
        int weaponType = switch (rule.job) {
            case HERO, PALADIN, DAWNWARRIOR4 -> 130;
            case DARKKNIGHT -> 143;
            case ARAN4 -> 144;
            case MARKSMAN -> 146;
            case BOWMASTER, WINDARCHER4 -> 145;
            case BLADE_MASTER, SHADOWER -> 133;
            case NIGHTLORD, NIGHTWALKER4 -> 147;
            case THUNDERBREAKER4, BUCCANEER -> 148;
            case CORSAIR -> 149;
            case ZERO -> 157;
            default -> 138;
        };
        when(weapon.getItemId()).thenReturn(weaponType * 10000);
        when(owner.getSkillLevel(rule.id)).thenReturn(30);
        when(owner.getMp()).thenReturn(10000);
        when(owner.getCurrentMaxHp()).thenReturn(5000);
        when(owner.getHp()).thenReturn(5000);
        when(owner.applyHpMpChange(0, 0, -80)).thenReturn(true);
        when(field.getPointBelow(any(Point.class))).thenAnswer(v -> {
            Point probe = v.getArgument(0);
            return new Point(probe.x, probe.y + 35);
        });
        // TMS282.5 原表在本服加载后的30级主节点，伤害、段数、目标数、时间、冷却、MP。
        int[] data = switch (rule) {
            case DEATH_FAULT -> new int[]{880, 14, 15, -1000, 25, 500};
            case INSTINCT -> new int[]{400, 6, 6, 20000, 120, 1000};
            case UNITY -> new int[]{100, 1, 1, 30000, 60, 1000};
            case HAMMER -> new int[]{100, 1, 1, -1000, 60, 1000};
            case THOR -> new int[]{535, 6, 4, -1000, 3, 400};
            case BEHOLDER -> new int[]{260, 6, 10, -1000, 20, 1000};
            case DARK_AURA -> new int[]{590, 5, 3, 40000, 120, 1000};
            case PUNISHER -> new int[]{850, 5, 1, 20000, 25, 500};
            case NOVA -> new int[]{550, 12, 1, -1000, 25, 500};
            case IFRIT -> new int[]{440, 6, 12, -1000, 60, 1000};
            case ICE_AGE -> new int[]{385, 5, 15, 20000, 120, 1000};
            case THUNDER_BREAK -> new int[]{100, 1, 1, -1000, 40, 1000};
            case JUPITER -> new int[]{871, 8, 1, 40000000, 120, 1000};
            case PEACEMAKER -> new int[]{770, 4, 6, 12000, 10, 350};
            case RAIN -> new int[]{100, 1, 1, 70000, 120, 1000};
            case AFTERIMAGE -> new int[]{880, 3, 1, 30000, 120, 800};
            case QUIVER -> new int[]{550, 9, 6, 40000, 120, 1000};
            case SILHOUETTE -> new int[]{1670, 3, 1, -1000, 2, 0};
            case TRUE_SNIPE -> new int[]{2090, 14, 12, 2000, 60, 1000};
            case MAGAZINE -> new int[]{100, 1, 1, 60000, 120, 750};
            case SPREAD -> new int[]{379, 1, 1, 30000, 120, 1000};
            case THROWING_TALISMAN -> new int[]{100, 1, 1, 60000, 120, 1000};
            case ASSAULT -> new int[]{1320, 6, 12, -1000, 60, 300};
            case EVISCERATE -> new int[]{100, 1, 1, 10000, 14, 650};
            case FORMATION -> new int[]{1545, 11, 6, -1000, 120, 1200};
            case PHANTOM -> new int[]{100, 1, 1, -1000, 12, 750};
            case LORD -> new int[]{924, 10, 10, 55000, 120, 1000};
            case DASH -> new int[]{1320, 10, 8, -1000, 1, 350};
            case DEAD_EYE -> new int[]{1022, 15, 12, 3480000, 30, 850};
            case ELYSION -> new int[]{710, 6, 15, 30000, 120, 1000};
            case FLARE -> new int[]{1320, 7, 10, -1000, 12, 80};
            case FLAME -> new int[]{1100, 1, 15, 18000, 20, 500};
            case GALE -> new int[]{640, 3, 10, 10000000, 0, 500};
            case WIND_SPIRIT -> new int[]{925, 5, 1, 8000, 10, 500};
            case WIND_WALL -> new int[]{100, 1, 1, 30000, 60, 1000};
            case SPEAR -> new int[]{792, 2, 1, 30000, 60, 1000};
            case SERVANT -> new int[]{100, 1, 1, 20000, 120, 1000};
            case SHADOW_BITE -> new int[]{990, 14, 15, 20000, 15, 1500};
            case LIGHTNING -> new int[]{650, 6, 5, 52000, 120, 1000};
            case SHARK -> new int[]{2420, 7, 15, -1000, 8, 500};
            case LIGHTNING_SPEAR -> new int[]{330, 6, 8, -1000, 7, 500};
            case BOLT_COMBO -> new int[]{1430, 5, 4, 60000, 120, 1000};
            case ADRENALINE -> new int[]{100, 1, 1, 5000, 30, 1000};
            case AWAKENING -> new int[]{1430, 14, 12, 6000, 0, 0};
            case TIGER -> new int[]{962, 7, 10, -1000, 0, 200};
            case BLIZZARD -> new int[]{100, 1, 10, -1000, 60, 1200};
            case BREAK -> new int[]{1909, 8, 12, -1000, 15, 1000};
            case BREATH -> new int[]{1760, 7, 12, 3000, 0, 0};
            case RECALL -> new int[]{594, 3, 12, 3000, 2, 0};
            case LIMIT -> new int[]{450, 5, 15, 25000, 120, 0};
            case JOIN -> new int[]{100, 1, 12, -1000, 120, 0};
            case FLASH -> new int[]{1430, 6, 8, -1000, 40, 0};
            case WEAPON -> new int[]{550, 6, 9, -1000, 15, 0};
        };
        StatEffect cost = register(rule.id, data[3], data[4]);
        when(cost.getMpCon()).thenReturn((short) data[5]);
        when(cost.getDamage()).thenReturn(data[0]);
        when(cost.getAttackCount()).thenReturn(data[1]);
        when(cost.getMobCount()).thenReturn(data[2]);
        return cost;
    }

    private void summonFor(int id) {
        var summon = mock(org.gms.server.maps.Summon.class);
        when(owner.getSummonByKey(id)).thenReturn(summon);
        when(owner.getSkillLevel(id)).thenReturn(30);
        when(summon.getOwner()).thenReturn(owner);
        when(summon.getSkill()).thenReturn(id);
        when(summon.getPosition()).thenReturn(new Point(-30, 21));
        when(summon.getObjectId()).thenReturn(115);
        when(field.getMapObject(115)).thenReturn(summon);
    }

    private void castRule(VSkillRule rule) {
        VSkillCast.use(owner, rule.id, 12345 + time.get(), time::get);
    }

    @ParameterizedTest
    @EnumSource(VSkillRule.class)
    void verifiesEveryRemainingEntryAndDoesNotLetChildrenUseTheGenericRoute(VSkillRule rule) {
        var cost = equipRule(rule);
        assertEquals(!rule.existing(), VSkillCast.handles(rule.id));
        if (rule.existing()) {
            assertEquals(rule == VSkillRule.HAMMER, BlessedHammer.handles(rule.id));
            return;
        }
        if (rule.child() || rule.triggered() || rule == VSkillRule.ADRENALINE) {
            castRule(rule);
            verify(cost, never()).applyTo(owner);
            assertTrue(packets.isEmpty());
            return;
        }
        switch (rule) {
            case INSTINCT -> {
                when(owner.getSkillLevel(1121008)).thenReturn(30);
                when(owner.getBuffedValue(org.gms.client.BuffStat.COMBO)).thenReturn(5);
            }
            case BEHOLDER -> summonFor(1321007);
            case IFRIT -> summonFor(2121005);
            case FLAME -> summonFor(12001004);
            case SHADOW_BITE -> when(owner.learnedSkillRank(14120008)).thenReturn(30);
            case DEAD_EYE, THROWING_TALISMAN -> when(owner.getBuffedValue(org.gms.client.BuffStat.SOULARROW)).thenReturn(1);
            case SHARK -> {
                castRule(rule);
                verify(cost, never()).applyTo(owner);
                for (int i = 0; i < 2; i++) VSkillCast.ownerAttacked(owner, 15111001, Map.of(789, 1));
            }
            default -> { }
        }
        try (var force = mockStatic(org.gms.client.ZeroTimeForce.class)) {
            force.when(() -> org.gms.client.ZeroTimeForce.canPay(owner, rule.id)).thenReturn(true);
            force.when(() -> org.gms.client.ZeroTimeForce.spend(owner, rule.id)).thenReturn(true);
            castRule(rule);
            assertFalse(packets.isEmpty(), rule.name());
            assertEquals(1, phases(0));
            assertEquals(rule.id, bytes(packets.getFirst()).getInt(6));
            if (rule.job == Job.ZERO) force.verify(() -> org.gms.client.ZeroTimeForce.spend(owner, rule.id));
            else if (rule != VSkillRule.SILHOUETTE) verify(cost).applyTo(owner);
            if (rule == VSkillRule.TRUE_SNIPE) VSkillCast.aim(owner, 12345, new Point(-90, 21));
            if (rule == VSkillRule.MAGAZINE || rule == VSkillRule.DEAD_EYE) castRule(rule);
            if (rule == VSkillRule.ICE_AGE) {
                register(2221006, 0, 0);
                var thunder = SkillFactory.getSkill(2221006);
                when(thunder.getElement()).thenReturn(org.gms.server.life.Element.LIGHTING);
            }
            if (rule == VSkillRule.SERVANT) {
                register(NightWalker.LUCKY_SEVEN, 0, 0);
                when(owner.getSkillLevel(NightWalker.LUCKY_SEVEN)).thenReturn(30);
            }
            int source = switch (rule) {
                case SPREAD, THROWING_TALISMAN -> 4121007;
                case SERVANT, SPEAR -> NightWalker.LUCKY_SEVEN;
                case ICE_AGE -> 2221006;
                case BLIZZARD -> 21001010;
                default -> 1121008;
            };
            VSkillCast.ownerAttacked(owner, source, Map.of(789, 2));
            advance(3600);
            if (switch (rule) {
                case THOR, BEHOLDER, DARK_AURA, PUNISHER, NOVA, IFRIT, ICE_AGE, JUPITER, RAIN, QUIVER,
                        PEACEMAKER, TRUE_SNIPE, SILHOUETTE, SPREAD, THROWING_TALISMAN, ASSAULT,
                        EVISCERATE, FORMATION, DASH, DEAD_EYE, FLAME, WIND_SPIRIT, SPEAR, SERVANT,
                        SHADOW_BITE, LIGHTNING, SHARK, LIGHTNING_SPEAR, BREAK, BLIZZARD,
                        LIMIT, JOIN, FLASH, WEAPON -> true;
                default -> false;
            }) assertTrue(hp.get() < 1_000_000_000, rule.name());
            VSkillCast.leave(owner);
            long saved = hp.get();
            int size = packets.size();
            advance(125_000);
            assertEquals(saved, hp.get());
            assertEquals(size, packets.size());
        }
    }

    @ParameterizedTest
    @EnumSource(VSkillRule.class)
    void anotherClassCannotUseAnyOfTheRemainingEntries(VSkillRule rule) {
        if (rule.existing()) return;
        var cost = equipRule(rule);
        when(owner.getJob()).thenReturn(Job.BEGINNER);
        castRule(rule);
        assertTrue(packets.isEmpty());
        verify(cost, never()).applyTo(owner);
        verify(owner, never()).addCooldown(anyInt(), anyLong(), anyLong());
    }

    @Test
    void ifritRequiresAnOwnedSummonActuallyOnThisMapBeforePaying() {
        var cost = equipRule(VSkillRule.IFRIT);
        summonFor(2121005);
        when(field.getMapObject(115)).thenReturn(null);
        castRule(VSkillRule.IFRIT);
        verify(cost, never()).applyTo(owner);
        assertTrue(packets.isEmpty());
    }

    @Test
    void dragonMovesThroughBothHiddenPhasesOnlyByTheOwnerActions() {
        equipRule(VSkillRule.BREAK);
        castRule(VSkillRule.BREAK);
        advance(200);
        VSkillExpansion.fusion(owner);
        advance(1100);
        castRule(VSkillRule.BREAK);
        advance(1850);
        assertEquals(List.of(400021046, 400020046, 400020051),
                packets.stream().filter(packet -> packet.length == 23 && packet[11] == 0)
                        .map(packet -> bytes(packet).getInt(6)).toList());
    }

    @Test
    void sniperRejectsRemoteCrosshairAndExpiresAimBeforeProtection() {
        equipRule(VSkillRule.TRUE_SNIPE);
        castRule(VSkillRule.TRUE_SNIPE);
        VSkillCast.aim(owner,12345,new Point(-700,21));
        advance(2001);
        VSkillCast.aim(owner,14346,new Point(-90,21));
        assertEquals(0, VSkillCast.incoming(owner, 500));
        advance(3010);
        assertEquals(500, VSkillCast.incoming(owner, 500));
        assertEquals(1_000_000_000, hp.get());
    }

    @Test
    void actualDualBladeFinishesSelectEachPhantomSequenceAndRequireBothSkills() {
        var cost = equipRule(VSkillRule.PHANTOM);
        when(owner.getSkillLevel(4341004)).thenReturn(30);
        VSkillCast.ownerAttacked(owner, 4341004, Map.of(789, 1));
        verify(cost, never()).applyTo(owner);
        when(owner.getSkillLevel(4341009)).thenReturn(30);
        VSkillCast.ownerAttacked(owner, 4341004, Map.of(789, 1));
        verify(cost).applyTo(owner);
        assertTrue(phases(1) > 0);
        VSkillCast.leave(owner);
        VSkillCast.ownerAttacked(owner, 4341009, Map.of(789, 1));
        verify(cost, times(2)).applyTo(owner);
    }

    @Test
    void ninthThunderLinkFiresTheLanceButNoClientButtonCanForceIt() {
        var cost = equipRule(VSkillRule.LIGHTNING_SPEAR);
        equipRule(VSkillRule.SHARK);
        castRule(VSkillRule.SHARK);
        for (int i = 0; i < 8; i++) VSkillCast.ownerAttacked(owner, 15111001, Map.of(789, 6));
        verify(cost, never()).applyTo(owner);
        VSkillCast.ownerAttacked(owner, 15111001, Map.of(789, 6));
        verify(cost).applyTo(owner);
        advance(2100);
        assertEquals(1, phases(1));
        assertEquals(4, phases(6));
    }

    @Test
    void trueAwakeningSelectsTheChildWithoutGivingTheChildAClientEntry() {
        var cost = equipRule(VSkillRule.ADRENALINE);
        when(owner.getSkillLevel(21110016)).thenReturn(20);
        when(owner.getSkillLevel(21120003)).thenReturn(30);
        when(owner.getSkillLevel(21120064)).thenReturn(1);
        castRule(VSkillRule.ADRENALINE);
        verify(cost, never()).applyTo(owner);
        when(owner.hasActiveBuff(21120003)).thenReturn(true);
        castRule(VSkillRule.ADRENALINE);
        verify(cost).applyTo(owner);
        assertEquals(400011146, bytes(packets.getFirst()).getInt(6));
        advance(5999);
        assertEquals(12, phases(1));
        VSkillCast.leave(owner);
        packets.clear();
        when(owner.hasActiveBuff(21120003)).thenReturn(false);
        when(owner.hasActiveBuff(21110016)).thenReturn(true);
        castRule(VSkillRule.ADRENALINE);
        assertEquals(400011144, bytes(packets.getFirst()).getInt(6));
        advance(11999);
        assertEquals(12, phases(1));
    }

    @Test
    void delayedAwakeningKeepsEachWaveInsideTheOriginalWindow() {
        var cost = equipRule(VSkillRule.ADRENALINE);
        doAnswer(call -> {
            time.set(640);
            return true;
        }).when(cost).applyTo(owner);
        learn(21110016, 20);
        learn(21120003, 30);
        learn(21120064, 1);
        when(owner.hasActiveBuff(21120003)).thenReturn(true);
        castRule(VSkillRule.ADRENALINE);
        time.set(1270);
        queue.remove().action().run();
        assertEquals(3, phases(1));
        advance(5999);
        assertEquals(12, phases(1));
        advance(9000);
        assertEquals(12, phases(1));
    }

    @Test
    void neitherLegacyOverSwingNorDirectCombatPacketsCanSubstituteForBeyondKeys() {
        var cost = equipRule(VSkillRule.TIGER);
        when(owner.getSkillLevel(21120002)).thenReturn(30);
        for (int skill : new int[]{21120002, 21121016, 21121017, 21121022}) {
            VSkillCast.ownerAttacked(owner, skill, Map.of(789, 1));
        }
        verify(cost, never()).applyTo(owner);
        when(owner.getSkillLevel(21121022)).thenReturn(30);
        for (int skill : new int[]{21121022, 21121016, 21121017, 21121022}) {
            VSkillCast.ownerAttacked(owner, skill, Map.of(789, 1));
        }
        verify(cost, never()).applyTo(owner);
        assertTrue(packets.isEmpty());
    }

    @Test
    void flareRequiresActualMoonOrSunStateAndAnAttack() {
        var cost = equipRule(VSkillRule.FLARE);
        learn(VSkillStance.SUN, 10);
        press(VSkillStance.SUN);
        VSkillCast.release(owner, VSkillStance.SUN);
        VSkillCast.ownerAttacked(owner, 11001226, Map.of(789, 1));
        verify(cost, never()).applyTo(owner);
        when(owner.hasActiveBuff(11001025)).thenReturn(true);
        VSkillCast.ownerAttacked(owner, 11001226, Map.of(789, 1));
        verify(cost).applyTo(owner);
        advance(809);
        verify(field, never()).hitMonster(eq(owner), eq(mob), anyLong());
        advance(810);
        assertEquals(23, events(VSkillRule.FLARE, 0).getFirst().limit());
        assertEquals(1, events(VSkillRule.FLARE, 1).size());
        advance(1200);
        assertTrue(events(VSkillRule.FLARE, 6).isEmpty());
        verify(field).hitMonster(eq(owner), eq(mob), anyLong());
    }

    @Test
    void solarFlareKeepsItsCastPositionAndCancelsOnLeavingTheMap() {
        equipRule(VSkillRule.FLARE);
        learn(VSkillStance.SUN, 10);
        press(VSkillStance.SUN);
        VSkillCast.ownerAttacked(owner, 11001226, Map.of(789, 1));
        when(owner.getPosition()).thenReturn(new Point(1500, 200));
        advance(810);
        assertEquals(new Point(13, 21), pointAt(events(VSkillRule.FLARE, 1).getFirst(), 14));
        advance(13000);
        when(owner.getPosition()).thenReturn(new Point(13, 21));
        VSkillCast.ownerAttacked(owner, 11001226, Map.of(789, 1));
        assertEquals(2, events(VSkillRule.FLARE, 0).size());
        advance(13809);
        VSkillCast.leave(owner);
        advance(14200);
        verify(field).hitMonster(eq(owner), eq(mob), anyLong());
    }

    @Test
    void sonicWoundsComeOnlyFromThreeResolvedHits() {
        equipRule(VSkillRule.EVISCERATE);
        for (int hit = 0; hit < 3; hit++) VSkillExpansion.linked(owner, 400041039, Map.of(789, 3));
        castRule(VSkillRule.EVISCERATE);
        assertEquals(1, phases(4));
        assertEquals(0, VSkillCast.incoming(owner, 555));
    }

    @Test
    void mageOrbBoostsLightningOnTheActualContactOnly() {
        equipRule(VSkillRule.JUPITER);
        castRule(VSkillRule.JUPITER);
        advance(500);
        assertEquals(1.12, VSkillAuras.multiplier(owner, mob, org.gms.server.life.Element.LIGHTING, true), 1e-6);
        assertEquals(1, VSkillAuras.multiplier(owner, mob, org.gms.server.life.Element.ICE, true), 1e-6);
        VSkillCast.leave(owner);
        assertEquals(1, VSkillAuras.multiplier(owner, mob, org.gms.server.life.Element.LIGHTING, true), 1e-6);
    }

    @Test
    void threeLearnedBowmasterChildrenCannotCastDirectly() {
        for (int id : new int[]{400030002, 400031029, 400031054}) {
            equipRule(id == 400030002 ? VSkillRule.RAIN : VSkillRule.AFTERIMAGE);
            StatEffect child = register(id, 5000, 100);
            when(owner.getSkillLevel(id)).thenReturn(30);
            assertTrue(VSkillCast.handles(id));
            press(id);
            verify(child, never()).applyTo(owner);
        }
        assertTrue(packets.isEmpty());
    }

    private void press(int id) {
        VSkillCast.use(owner, id, 12345 + time.get(), time::get);
    }

    private void learn(int id, int rank) {
        var cost = register(id, 15000, 0);
        var skill = SkillFactory.getSkill(id);
        when(skill.getEffect(rank)).thenReturn(cost);
        when(owner.getSkillLevel(id)).thenReturn(rank);
    }

    @Test
    void solarLunarSwitchingCancelsPreviousAndCannotStayOnAfterLeave() {
        equipRule(VSkillRule.FLARE);
        learn(VSkillStance.SUN, 10);
        learn(VSkillStance.MOON, 10);
        press(VSkillStance.SUN);
        assertEquals(1.10, VSkillExpansion.multiplier(owner, mob, null, false), 1e-6);
        press(VSkillStance.MOON);
        assertArrayEquals(PacketCreator.skillCancel(owner, VSkillStance.SUN).getBytes(), packets.get(1));
        assertEquals(1, VSkillExpansion.multiplier(owner, mob, null, false));
        VSkillCast.ownerAttacked(owner, 11001226, Map.of(789, 1));
        assertEquals(400011049, events(VSkillRule.FLARE, 0).getFirst().getInt(23));
        assertEquals(1, events(VSkillRule.FLARE, 6).size());
        VSkillCast.release(owner, VSkillStance.MOON);
        assertArrayEquals(PacketCreator.skillCancel(owner, VSkillStance.MOON).getBytes(), packets.getLast());
        press(VSkillStance.SUN);
        advance(1150);
        assertTrue(events(VSkillRule.FLARE, 1).isEmpty());
        verify(field).hitMonster(eq(owner), eq(mob), anyLong());
        VSkillCast.leave(owner);
        assertEquals(1, VSkillExpansion.multiplier(owner, mob, null, false));
    }

    @Test
    void periodicComboReachesOneThousandAndMaximumUsesASeparateCooldown() {
        var cost = equipRule(VSkillRule.ADRENALINE);
        learn(21100019, 19);
        learn(21110016, 20);
        learn(21120003, 30);
        learn(21120064, 1);
        var combo = new AtomicLong(970);
        when(owner.getCombo()).thenAnswer(call -> (short) combo.get());
        doAnswer(call -> {
            combo.set((short) call.getArgument(0));
            return null;
        }).when(owner).setCombo(anyShort());
        press(21120003);
        press(21110016);
        assertTrue(packets.isEmpty());
        VSkillCast.ownerAttacked(owner, 21120005, Map.of(789, 2));
        advance(4999);
        assertEquals(970, combo.get());
        advance(5001);
        assertEquals(0, combo.get());
        assertEquals(21110016, bytes(packets.getFirst()).getInt(6));
        press(21120003);
        verify(owner).addCooldown(eq(21120003), anyLong(), eq(120000L));
        assertEquals(21120003, bytes(packets.getLast()).getInt(6));
        castRule(VSkillRule.ADRENALINE);
        assertEquals(400011146, bytes(packets.getLast()).getInt(6));
        advance(12000);
        castRule(VSkillRule.ADRENALINE);
        verify(cost).applyTo(owner);
        advance(15001);
        assertEquals(500, combo.get());
    }

    @Test
    void blizzardRequires282DirectSkillsAndActualLivingCursedHits() {
        var storm = VSkillRule.BLIZZARD;
        equipRule(storm);
        castRule(storm);
        for (int id : new int[]{0, 1121008, 21120002, 21120003, 400011121, 400011122, 400011123}) {
            assertFalse(VSkillSeries.blizzardSource(id));
            VSkillCast.ownerAttacked(owner, id, Map.of(789, 1));
        }
        var newcomer = enemy(790, -27, 21);
        when(field.getMonsters()).thenReturn(List.of(mob, newcomer));
        VSkillCast.ownerAttacked(owner, 21001010, Map.of(789, 0, 790, 1));
        assertTrue(events(storm, 1).isEmpty());
        var hits = new LinkedHashMap<Integer, Integer>();
        hits.put(791, 1); // removed
        hits.put(790, 1); // alive but not marked
        hits.put(789, 2);
        VSkillCast.ownerAttacked(owner, 21001010, hits);
        assertEquals(1, events(storm, 1).size());
        assertEquals(mob.getPosition(), pointAt(events(storm, 1).getFirst(), 14));
        advance(399);
        VSkillCast.ownerAttacked(owner, 21001010, hits);
        assertEquals(1, events(storm, 1).size());
        advance(400);
        VSkillCast.ownerAttacked(owner, 21001010, hits);
        assertEquals(2, events(storm, 1).size());
    }

    @Test
    void blizzardBeyondCommandsLinkEveryActualLegAndTigerWithoutBreakingTheChain() {
        var storm = VSkillRule.BLIZZARD;
        var cost = equipRule(storm);
        var tiger = equipRule(VSkillRule.TIGER);
        learn(21110031, 20);
        learn(21121022, 30);
        register(21121016, 0, 0);
        register(21121017, 0, 0);
        castRule(storm);
        for (int i = 0; i < 4; i++) {
            advance(i * 400L);
            press(21121022);
            assertEquals(i + 1, events(storm, 1).size());
        }
        verify(cost).applyTo(owner);
        verify(tiger).applyTo(owner);
        assertEquals(1, events(VSkillRule.TIGER, 1).size());
        verify(owner, times(4)).dptOnDamage(eq(storm.id), anyLong());
    }

    @Test
    void blizzardMahaLinksPaidHitsWithoutRecursionOrSecondCharge() {
        var storm = VSkillRule.BLIZZARD;
        var cost = equipRule(storm);
        var maha = equip(MAHA);
        castRule(storm);
        use(MAHA);
        advance(1000);
        verify(cost).applyTo(owner);
        verify(maha).applyTo(owner);
        verify(owner, times(4)).dptOnDamage(eq(MAHA.id), anyLong());
        assertEquals(2, events(storm, 1).size());
        VSkillCast.leave(owner);
        VSkillExpansion.blizzardHit(owner, field, MAHA.id, Map.of(789, 2));
        assertEquals(2, events(storm, 1).size());
    }

    @Test
    void blizzardSortsByMaximumHpAndUsesDistinctOpeningAndAuraBounds() {
        var storm = VSkillRule.BLIZZARD;
        equipRule(storm);
        var high = enemy(790, -487, -379); // (-500,-400)
        var aura = enemy(791, 563, 221); // (+550,+200)
        var out = enemy(792, 564, 221);
        when(high.getMaxHp()).thenReturn(100000L);
        when(mob.getMaxHp()).thenReturn(1000L);
        when(out.getMaxHp()).thenReturn(200000L);
        when(field.getMonsters()).thenReturn(List.of(mob, high, aura, out));
        castRule(storm);
        var first = events(storm, 6).getFirst();
        assertEquals(2, first.get(22));
        assertEquals(high.getPosition(), pointAt(first, 23));
        advance(1000);
        var next = events(storm, 6).getLast();
        assertEquals(2, next.get(22));
        assertEquals(aura.getPosition(), pointAt(next, 27));
        VSkillCast.ownerAttacked(owner, 21001010, Map.of(792, 1));
        assertTrue(events(storm, 1).isEmpty());
        VSkillCast.ownerAttacked(owner, 21001010, Map.of(789, 1, 790, 1));
        assertEquals(high.getPosition(), pointAt(events(storm, 1).getFirst(), 14));
    }

    @Test
    void blizzardDoesNotInheritMarksByObjectIdOrAfterExpiry() {
        var storm = VSkillRule.BLIZZARD;
        equipRule(storm);
        castRule(storm);
        var replacement = enemy(789, -90, 21);
        when(field.getMonsters()).thenReturn(List.of(replacement));
        VSkillCast.ownerAttacked(owner, 21001010, Map.of(789, 1));
        assertTrue(events(storm, 1).isEmpty());
        advance(1000);
        when(replacement.getPosition()).thenReturn(new Point(620, 21));
        advance(16000);
        VSkillCast.ownerAttacked(owner, 21001010, Map.of(789, 1));
        assertTrue(events(storm, 1).isEmpty());
        when(replacement.getPosition()).thenReturn(new Point(-90, 21));
        advance(17000);
        VSkillCast.ownerAttacked(owner, 21001010, Map.of(789, 1));
        assertEquals(1, events(storm, 1).size());
        advance(20000);
        VSkillCast.ownerAttacked(owner, 21001010, Map.of(789, 1));
        assertEquals(1, events(storm, 1).size());
    }

    @Test
    void blizzardIceBlockUsesChildBoundsAndCannotReflectOrBypassImmunity() {
        var storm = VSkillRule.BLIZZARD;
        equipRule(storm);
        var inside = enemy(790, -840, -729);
        var outside = enemy(791, 661, 421);
        when(field.getMonsters()).thenReturn(List.of(mob, inside, outside));
        var counter = mock(org.gms.server.life.MobSkill.class);
        when(counter.getType()).thenReturn(org.gms.server.life.MobSkillType.PHYSICAL_AND_MAGIC_COUNTER);
        when(counter.getX()).thenReturn(400);
        var active = mock(org.gms.client.status.MonsterStatusEffect.class);
        when(active.getMobSkill()).thenReturn(counter);
        when(mob.getStati(MonsterStatus.WEAPON_REFLECT)).thenReturn(active);
        when(mob.isBuffed(MonsterStatus.WEAPON_REFLECT)).thenReturn(true);
        castRule(storm);
        VSkillCast.ownerAttacked(owner, 21001010, Map.of(789, 1));
        assertEquals(2, events(storm, 1).getFirst().get(22));
        verify(field).hitMonster(eq(owner), eq(inside), anyLong());
        verify(field, never()).hitMonster(eq(owner), eq(outside), anyLong());
        advance(400);
        when(mob.isBuffed(MonsterStatus.WEAPON_IMMUNITY)).thenReturn(true);
        VSkillCast.ownerAttacked(owner, 21001010, Map.of(789, 1));
        verify(field).hitMonster(eq(owner), eq(mob), anyLong());
        verify(owner, never()).addHP(-400);
    }

    @Test
    void realBeyondKeyboardChainConsumesEachLegAndTriggersTigerOnFourthPress() {
        var cost = equipRule(VSkillRule.TIGER);
        learn(21110031, 20);
        learn(21121022, 30);
        learn(21121016, 30);
        learn(21121017, 30);
        press(21121016);
        press(21121017);
        assertTrue(packets.isEmpty());
        for (int i = 0; i < 4; i++) {
            advance(i * 300L);
            press(21121022);
        }
        verify(effects.get(21121022)).applyTo(owner);
        verify(effects.get(21121016)).applyTo(owner);
        verify(effects.get(21121017)).applyTo(owner);
        verify(cost).applyTo(owner);
        assertEquals(2, phases(0));
        assertEquals(1, phases(6));
        assertEquals(1, phases(7));
        assertTrue(packets.stream().anyMatch(packet -> packet.length >= 23 && bytes(packet).getInt(6) == 400010070));
    }

    @Test
    void runeReductionFromCharacterCooldownIsNotOverwrittenByTheTemplate() {
        equipRule(VSkillRule.PUNISHER);
        var sent = new ArrayList<byte[]>();
        doAnswer(call -> {
            sent.add(call.<Packet>getArgument(0).getBytes());
            return null;
        }).when(owner).sendPacket(any(Packet.class));
        doAnswer(call -> {
            owner.sendPacket(PacketCreator.skillCooldown(400021001, 2));
            return null;
        }).when(owner).addCooldown(eq(400021001), anyLong(), eq(25000L));
        castRule(VSkillRule.PUNISHER);
        assertArrayEquals(PacketCreator.skillCooldown(400021001, 25).getBytes(), sent.get(0));
        assertArrayEquals(PacketCreator.skillCooldown(400021001, 2).getBytes(), sent.get(1));
    }

    @Test
    void deadEyeSendsAcquiredTargetBeforeShotAndNeverMarksAgainAfterFiring() {
        equipRule(VSkillRule.DEAD_EYE);
        when(owner.getBuffedValue(org.gms.client.BuffStat.SOULARROW)).thenReturn(1);
        castRule(VSkillRule.DEAD_EYE);
        advance(550);
        assertEquals(2, phases(6));
        assertEquals(1, packets.getLast()[22]);
        assertEquals(-90, bytes(packets.getLast()).getShort(23));
        assertEquals(0, phases(1));
        castRule(VSkillRule.DEAD_EYE);
        advance(2000);
        assertEquals(2, phases(6));
        assertEquals(1, phases(1));
    }

    @Test
    void shadowSpearsKeepEveryActualVictimWithoutRedirectingToNearbyBosses() {
        equipRule(VSkillRule.SPEAR);
        var boss = enemy(790, -89, 21);
        when(boss.isBoss()).thenReturn(true);
        var other = enemy(791, -390, 110);
        when(field.getMonsters()).thenReturn(List.of(mob, boss, other));
        castRule(VSkillRule.SPEAR);
        VSkillCast.ownerAttacked(owner, NightWalker.LUCKY_SEVEN, Map.of(789, 5, 791, 3));
        var strikes = events(VSkillRule.SPEAR, 1);
        assertEquals(2, strikes.size());
        assertTrue(strikes.stream().anyMatch(p -> pointAt(p, 14).equals(mob.getPosition())));
        assertTrue(strikes.stream().anyMatch(p -> pointAt(p, 14).equals(other.getPosition())));
        for (var strike : strikes) {
            assertEquals(1, strike.get(22));
            assertEquals(pointAt(strike, 14), pointAt(strike, 23));
        }
        verify(field, never()).hitMonster(eq(owner), eq(boss), anyLong());
        verify(field).hitMonster(owner, mob, 19_800L);
        verify(field).hitMonster(owner, other, 19_800L);
    }

    @Test
    void shadowBiteCanTriggerSpearsOnBothArtVariantsButNotOnImmuneTargets() {
        equipRule(VSkillRule.SPEAR);
        equipRule(VSkillRule.SHADOW_BITE);
        when(owner.learnedSkillRank(14120008)).thenReturn(30);
        var boss = enemy(790, -110, 21);
        when(boss.isBoss()).thenReturn(true);
        var immune = enemy(791, -140, 21);
        when(immune.isBuffed(MonsterStatus.WEAPON_IMMUNITY)).thenReturn(true);
        when(field.getMonsters()).thenReturn(List.of(mob, immune, boss));
        castRule(VSkillRule.SPEAR);
        castRule(VSkillRule.SHADOW_BITE);
        assertEquals(1, events(VSkillRule.SHADOW_BITE, 6).size());
        assertEquals(1, events(VSkillRule.SHADOW_BITE, 1).size());
        var strikes = events(VSkillRule.SPEAR, 1);
        assertEquals(2, strikes.size());
        assertEquals(boss.getPosition(), pointAt(strikes.getFirst(), 23));
        assertEquals(mob.getPosition(), pointAt(strikes.getLast(), 23));
        verify(field).hitMonster(owner, boss, 15_840L);
        verify(field).hitMonster(owner, mob, 19_800L);
        verify(field, never()).hitMonster(eq(owner), eq(immune), anyLong());
    }

    @Test
    void shadowSpearIgnoresTownAndGoneTargetsAndKeepsTheSixthAndSeventyFifthLimits() {
        equipRule(VSkillRule.SPEAR);
        castRule(VSkillRule.SPEAR);
        when(field.isTown()).thenReturn(true);
        VSkillCast.ownerAttacked(owner, NightWalker.LUCKY_SEVEN, Map.of(789, 5));
        when(field.isTown()).thenReturn(false);
        VSkillCast.ownerAttacked(owner, NightWalker.LUCKY_SEVEN, Map.of(999, 5));
        VSkillCast.ownerAttacked(owner, NightWalker.LUCKY_SEVEN, Map.of(789, 0));
        assertTrue(events(VSkillRule.SPEAR, 1).isEmpty());
        for (int i = 0; i < 76; i++) VSkillCast.ownerAttacked(owner, NightWalker.LUCKY_SEVEN, Map.of(789, 5));
        assertEquals(63, events(VSkillRule.SPEAR, 1).size());
        assertEquals(12, events(VSkillRule.SPEAR, 6).size());
        var other = enemy(791, -99, 21);
        VSkillCast.ownerAttacked(owner, NightWalker.LUCKY_SEVEN, Map.of(791, 5));
        verify(field).hitMonster(owner, other, 19_800L);
        VSkillCast.leave(owner);
        VSkillExpansion.rapidFinish(owner, Map.of(791, 1));
        assertEquals(64, events(VSkillRule.SPEAR, 1).size());
    }

    @Test
    void shadowBiteSelectsTheBossHitArtForBossesOnly() {
        equipRule(VSkillRule.SHADOW_BITE);
        when(owner.learnedSkillRank(14120008)).thenReturn(30);
        when(mob.isBoss()).thenReturn(true);
        castRule(VSkillRule.SHADOW_BITE);
        assertEquals(1, phases(6));
        assertEquals(0, phases(1));
        VSkillCast.leave(owner);
        packets.clear();
        when(mob.isBoss()).thenReturn(false);
        castRule(VSkillRule.SHADOW_BITE);
        assertEquals(0, phases(6));
        assertEquals(1, phases(1));
    }

    @Test
    void windSpiritStopsSearchingAtEightSecondsButCompletesNineTicksFromItsFirstLateHit() {
        equipRule(VSkillRule.WIND_SPIRIT);
        when(field.getMonsters()).thenAnswer(call -> time.get() < 7700 ? List.of() : List.of(mob));
        castRule(VSkillRule.WIND_SPIRIT);
        advance(8100);
        assertEquals(3, phases(1));
        assertArrayEquals(PacketCreator.skillCancel(owner, 400031022).getBytes(), packets.getLast());
        int visible = packets.size();
        advance(17500);
        verify(field, times(12)).hitMonster(eq(owner), eq(mob), anyLong());
        assertEquals(visible, packets.size());
    }

    @Test
    void novaPoisonTicksKeepTheirDamageWithoutTriggeringIgnite() {
        var rule = VSkillRule.NOVA;
        equipRule(rule);
        when(mob.getPosition()).thenReturn(new Point(13, -149));
        castRule(rule);
        advance(1119);
        assertEquals(1, events(rule, 1).size());
        assertTrue(events(rule, 7).isEmpty());
        long beforeTick = hp.get();
        advance(1120);
        assertTrue(hp.get() < beforeTick);
        assertEquals(1, events(rule, 7).size());
        assertEquals(mob.getPosition(), pointAt(events(rule, 7).getFirst(), 23));
        assertTrue(events(rule, 6).isEmpty());

        VSkillCast.ownerAttacked(owner, 2121003, Map.of(789, 1));
        VSkillCast.ownerAttacked(owner, 2121003, Map.of(789, 1));
        advance(1320);
        assertEquals(3, events(rule, 6).size());
        assertTrue(events(rule, 6).stream().allMatch(p -> p.get(22) == 1));
        long afterIgnite = hp.get();
        advance(11000);
        assertTrue(hp.get() < afterIgnite);
        assertEquals(10, events(rule, 7).size());
        assertEquals(3, events(rule, 6).size());
        verify(field, times(14)).hitMonster(eq(owner), eq(mob), anyLong());
        // 一次接触、三次引爆各十二段，另有十次单段持续伤害。
        verify(field, times(58)).broadcastMessage(any(Packet.class));
    }

    @Test
    void novaEmptyIgniteClearsCloudsOnceWithoutApplyingExtraDamage() {
        var rule = VSkillRule.NOVA;
        equipRule(rule);
        when(mob.getPosition()).thenReturn(new Point(13, -149));
        castRule(rule);
        advance(1000);
        when(mob.getPosition()).thenReturn(new Point(1200, 21));
        VSkillCast.ownerAttacked(owner, 2121003, Map.of(789, 1));
        advance(1190);
        assertEquals(1, events(rule, 6).size());
        assertEquals(0, events(rule, 6).getFirst().get(22));
        assertEquals(1, events(rule, 7).size());
        verify(field, times(2)).hitMonster(eq(owner), eq(mob), anyLong());
        VSkillCast.leave(owner);
        advance(12500);
        assertEquals(1, events(rule, 7).size());
    }

    @Test
    void fireballsCanBeCastAgainDuringPriorBurnAndMapLeaveClearsBoth() {
        equipRule(VSkillRule.PUNISHER);
        when(field.getMonsters()).thenAnswer(call -> time.get() < 19700 ? List.of() : List.of(mob));
        castRule(VSkillRule.PUNISHER);
        advance(25010);
        assertEquals(1, phases(0));
        long previous = hp.get();
        castRule(VSkillRule.PUNISHER);
        assertEquals(2, phases(0));
        advance(26900);
        assertTrue(hp.get() < previous);
        VSkillCast.leave(owner);
        long saved = hp.get();
        advance(55000);
        assertEquals(saved, hp.get());
    }

    @Test
    void afterimageRequiresTenRealAttacksDuringCooldownAndCannotOverlapTheMainEffect() {
        var cost = equipRule(VSkillRule.AFTERIMAGE);
        castRule(VSkillRule.AFTERIMAGE);
        when(owner.skillIsCooling(400031020)).thenReturn(true);
        for (int i = 0; i < 10; i++) VSkillCast.ownerAttacked(owner, 3121004, Map.of(789, 3));
        assertEquals(1, phases(0));
        advance(30100);
        for (int i = 0; i < 9; i++) VSkillCast.ownerAttacked(owner, 3121004, Map.of(789, 3));
        assertEquals(1, phases(0));
        VSkillCast.ownerAttacked(owner, 3121004, Map.of(789, 3));
        advance(31100);
        assertEquals(2, phases(0));
        assertEquals(6, phases(6));
        verify(cost).applyTo(owner);
    }

    @Test
    void passiveTalismanUsesOnlyThrowingAttacksAndWaitsTenSecondsBetweenBlasts() {
        var cost = equipRule(VSkillRule.THROWING_TALISMAN);
        when(owner.getInventory(InventoryType.USE)).thenReturn(null);
        when(cost.canPayVSkillCost(owner)).thenReturn(false);
        castRule(VSkillRule.THROWING_TALISMAN);
        VSkillCast.ownerAttacked(owner, 4121006, Map.of(789, 3));
        assertEquals(0, phases(0));
        VSkillCast.ownerAttacked(owner, 4121007, Map.of(789, 3));
        assertEquals(1, phases(1));
        advance(9999);
        VSkillCast.ownerAttacked(owner, 4121007, Map.of(789, 3));
        assertEquals(1, phases(1));
        advance(10000);
        VSkillCast.ownerAttacked(owner, 4121007, Map.of(789, 3));
        assertEquals(2, phases(1));
        verify(cost, never()).applyTo(owner);
    }

    @Test
    void windWallPassiveCannotBlockDamageButStillLaunchesThreeWhirlwinds() {
        var cost = equipRule(VSkillRule.WIND_WALL);
        when(cost.canPayVSkillCost(owner)).thenReturn(false);
        castRule(VSkillRule.WIND_WALL);
        VSkillCast.ownerAttacked(owner, 11111000, Map.of(789, 1));
        assertEquals(3, phases(1));
        assertEquals(500, VSkillCast.incoming(owner, 500));
        when(cost.canPayVSkillCost(owner)).thenReturn(true);
        castRule(VSkillRule.WIND_WALL);
        assertEquals(0, VSkillCast.incoming(owner, 500));
        advance(1999);
        VSkillCast.ownerAttacked(owner, 11111000, Map.of(789, 1));
        assertEquals(3, phases(1));
        advance(2000);
        VSkillCast.ownerAttacked(owner, 11111000, Map.of(789, 1));
        assertEquals(6, phases(1));
        verify(cost).applyTo(owner);
    }

    @Test
    void lastActiveBoltBlocksTheFirstPassiveBoltUntilItsChildCooldownEnds() {
        equipRule(VSkillRule.LIGHTNING);
        castRule(VSkillRule.LIGHTNING);
        when(owner.skillIsCooling(400051007)).thenReturn(true);
        advance(51999);
        VSkillCast.ownerAttacked(owner, 15111001, Map.of(789, 1));
        assertEquals(1, phases(6));
        advance(54998);
        VSkillCast.ownerAttacked(owner, 15111001, Map.of(789, 1));
        assertEquals(0, phases(1));
        advance(54999);
        VSkillCast.ownerAttacked(owner, 15111001, Map.of(789, 1));
        assertEquals(1, phases(1));
    }

    @Test
    void firstActiveBoltRespectsChildCooldownButNotTheSixSecondPassiveLimit() {
        var cost = equipRule(VSkillRule.LIGHTNING);
        when(owner.skillIsCooling(400051007)).thenReturn(true);
        castRule(VSkillRule.LIGHTNING);
        VSkillCast.ownerAttacked(owner, 15111001, Map.of(789, 1));
        assertEquals(1, phases(1));
        advance(1000);
        when(owner.skillIsCooling(400051007)).thenReturn(false);
        castRule(VSkillRule.LIGHTNING);
        verify(cost).applyTo(owner);
        advance(2999);
        VSkillCast.ownerAttacked(owner, 15111001, Map.of(789, 1));
        assertEquals(0, phases(6));
        advance(3000);
        VSkillCast.ownerAttacked(owner, 15111001, Map.of(789, 1));
        assertEquals(1, phases(6));
    }

    @Test
    void lightningCooldownProcIsLimitedToOneNonBossEverySixSeconds() {
        var cost = equipRule(VSkillRule.LIGHTNING);
        when(owner.skillIsCooling(400051007)).thenReturn(true);
        castRule(VSkillRule.LIGHTNING);
        when(mob.isBoss()).thenReturn(true);
        VSkillCast.ownerAttacked(owner, 15111001, Map.of(789, 1));
        assertEquals(0, phases(0));
        when(mob.isBoss()).thenReturn(false);
        VSkillCast.ownerAttacked(owner, 15111001, Map.of(789, 1));
        advance(5999);
        VSkillCast.ownerAttacked(owner, 15111001, Map.of(789, 1));
        assertEquals(1, phases(1));
        advance(6000);
        VSkillCast.ownerAttacked(owner, 15111001, Map.of(789, 1));
        assertEquals(2, phases(1));
        verify(cost, never()).applyTo(owner);
    }

    private Monster enemy(int oid, int x, int y) {
        Monster enemy = mock(Monster.class);
        when(enemy.getObjectId()).thenReturn(oid);
        when(enemy.getPosition()).thenReturn(new Point(x, y));
        when(enemy.getStats()).thenReturn(mock(MonsterStats.class));
        when(enemy.isAlive()).thenReturn(true);
        when(enemy.getHp()).thenReturn(500_000L);
        when(field.getMonsterByOid(oid)).thenReturn(enemy);
        when(field.hitMonster(eq(owner), eq(enemy), anyLong()))
                .thenAnswer(call -> MonsterHit.applied(call.getArgument(2), false));
        return enemy;
    }

    private List<ByteBuffer> events(VSkillRule rule, int phase) {
        return packets.stream().filter(b -> b.length >= 23 && b[11] == phase)
                .map(VSkillCastTest::bytes).filter(b -> b.getInt(6) == rule.id).toList();
    }

    private static Point pointAt(ByteBuffer packet, int offset) {
        return new Point(packet.getShort(offset), packet.getShort(offset + 2));
    }

    @Test
    void lightningRootsAreReservedBeforeJumpingAndUseLastDamageCoordinates() {
        equipRule(VSkillRule.LIGHTNING);
        var second = enemy(790, -190, 21);
        var third = enemy(791, -290, 21);
        var fourth = enemy(792, -390, 21);
        var fifth = enemy(793, -790, 21);
        var sixth = enemy(794, -1190, 21);
        var tooFar = enemy(795, -1591, 21);
        when(field.getMonsters()).thenReturn(List.of(tooFar, sixth, fifth, fourth, third, second, mob));
        doAnswer(call -> {
            fourth.getPosition().translate(60, 0);
            return MonsterHit.applied(call.getArgument(2), false);
        }).when(field).hitMonster(eq(owner), eq(fourth), anyLong());
        castRule(VSkillRule.LIGHTNING);
        VSkillCast.ownerAttacked(owner, 0, Map.of(789, 1));
        var sparks = events(VSkillRule.LIGHTNING, 1);
        assertEquals(6, sparks.size());
        for (int i = 0; i < 4; i++) assertEquals(owner.getPosition(), pointAt(sparks.get(i), 14));
        assertEquals(new Point(-390, 21), pointAt(sparks.get(3), 23));
        assertEquals(pointAt(sparks.get(3), 23), pointAt(sparks.get(4), 14));
        assertEquals(pointAt(sparks.get(4), 23), pointAt(sparks.get(5), 14));
        assertEquals(new Point(-1190, 21), pointAt(sparks.get(5), 23));
        verify(field).hitMonster(owner, fourth, 49530L);
        verify(field).hitMonster(owner, fifth, 44580L);
        verify(field).hitMonster(owner, sixth, 39624L);
        verify(field, never()).hitMonster(eq(owner), eq(tooFar), anyLong());
        advance(2999);
        VSkillCast.ownerAttacked(owner, 0, Map.of(789, 1));
        assertEquals(6, phases(1));
    }

    @Test
    void oneActiveBoltUsesSevenLinesAndCanFireAgainAtThreeSeconds() {
        equipRule(VSkillRule.LIGHTNING);
        castRule(VSkillRule.LIGHTNING);
        VSkillCast.ownerAttacked(owner, 15111001, Map.of(789, 1));
        advance(3000);
        VSkillCast.ownerAttacked(owner, 0, Map.of(789, 1));
        verify(field, times(2)).hitMonster(owner, mob, 78232L);
        assertEquals(2, phases(6));
    }

    @Test
    void coolingLightningFromBasicAttackStopsAtFiveOrdinaryTargetsOrFirstFailedHit() {
        equipRule(VSkillRule.LIGHTNING);
        when(owner.skillIsCooling(400051007)).thenReturn(true);
        castRule(VSkillRule.LIGHTNING);
        Monster boss = enemy(790, -100, 21);
        when(boss.isBoss()).thenReturn(true);
        var a = enemy(791, -490, 21);
        var b = enemy(792, -890, 21);
        var c = enemy(793, -1290, 21);
        var d = enemy(794, -1690, 21);
        var e = enemy(795, -2090, 21);
        when(field.getMonsters()).thenReturn(List.of(boss, mob, a, b, c, d, e));
        VSkillCast.ownerAttacked(owner, 0, Map.of(789, 1));
        assertEquals(5, phases(1));
        assertEquals(owner.getPosition(), pointAt(events(VSkillRule.LIGHTNING, 0).getFirst(), 14));
        verify(field).hitMonster(owner, d, 23400L);
        verify(field, never()).hitMonster(eq(owner), eq(boss), anyLong());
        verify(field, never()).hitMonster(eq(owner), eq(e), anyLong());
        advance(6000);
        doReturn(MonsterHit.NONE).when(field).hitMonster(eq(owner), eq(a), anyLong());
        VSkillCast.ownerAttacked(owner, 0, Map.of(789, 1));
        assertEquals(6, phases(1));
        verify(field, times(1)).hitMonster(eq(owner), eq(b), anyLong());
    }

    @Test
    void afterimageTracksCurrentDirectionAndOnlyListedHitsExtendTheThreeSecondWindow() {
        equipRule(VSkillRule.AFTERIMAGE);
        castRule(VSkillRule.AFTERIMAGE);
        advance(249);
        assertEquals(1, phases(1));
        when(owner.isFacingLeft()).thenReturn(false);
        when(owner.getPosition()).thenReturn(new Point(-220, 40));
        advance(250);
        assertEquals(1, phases(1));
        advance(251); // 调度器在 1ms 发第一箭，第二箭至少间隔 250ms。
        var shots = events(VSkillRule.AFTERIMAGE, 1);
        assertEquals(2, shots.size());
        assertEquals(0, shots.getLast().get(13));
        assertEquals(new Point(-220, 40), pointAt(shots.getLast(), 14));
        assertEquals(mob.getPosition(), pointAt(shots.getLast(), 23));
        VSkillCast.ownerAttacked(owner, 1121008, Map.of(789, 7));
        advance(3000);
        assertEquals(12, phases(1));
        VSkillCast.ownerAttacked(owner, 3121004, Map.of(789, 8));
        VSkillCast.ownerAttacked(owner, 3121020, Map.of(789, 8));
        advance(6000);
        assertEquals(24, phases(1));
        advance(30100);
        assertEquals(24, phases(1));
    }

    @Test
    void afterimageCannotBankTimeOnAnEmptyMapOrCountUnrelatedSkills() {
        equipRule(VSkillRule.AFTERIMAGE);
        when(mob.isAlive()).thenReturn(false);
        castRule(VSkillRule.AFTERIMAGE);
        advance(3010);
        when(mob.isAlive()).thenReturn(true);
        advance(30100);
        assertEquals(0, phases(1));
        when(owner.skillIsCooling(400031020)).thenReturn(true);
        for (int i = 0; i < 10; i++) VSkillCast.ownerAttacked(owner, 1121008, Map.of(789, 9));
        for (int i = 0; i < 9; i++) VSkillCast.ownerAttacked(owner, 3101005, Map.of(789, 3));
        assertEquals(1, phases(0));
        VSkillCast.ownerAttacked(owner, 3121020, Map.of(789, 3));
        advance(31100);
        assertEquals(6, phases(6));
        var start = events(VSkillRule.AFTERIMAGE, 0).getLast();
        assertEquals(owner.getPosition(), pointAt(start, 14));
        assertEquals(pointAt(start, 14), pointAt(events(VSkillRule.AFTERIMAGE, 6).getFirst(), 14));
    }

    @Test
    void quiverPrefersTheHighestHpStruckBossAndKeepsTheImpactWhenItMoves() {
        equipRule(VSkillRule.QUIVER);
        var lower = enemy(790, 40, 21);
        var boss = enemy(791, -370, 21);
        var boundary = enemy(792, -490, -99);
        var outside = enemy(793, -491, 21);
        when(lower.isBoss()).thenReturn(true);
        when(lower.getMaxHp()).thenReturn(80000L);
        when(boss.isBoss()).thenReturn(true);
        when(boss.getMaxHp()).thenReturn(100000L);
        when(field.getMonsters()).thenReturn(List.of(mob, lower, boss, boundary, outside));
        castRule(VSkillRule.QUIVER);
        VSkillCast.ownerAttacked(owner, 3121004, Map.of(789, 1, 790, 1, 791, 1));
        advance(49);
        assertEquals(1, phases(1));
        boss.getPosition().translate(200, 0);
        advance(50);
        assertEquals(2, phases(1));
        advance(250);
        var shots = events(VSkillRule.QUIVER, 1);
        assertEquals(6, shots.size());
        for (var packet : shots) assertEquals(new Point(-370, 21), pointAt(packet, 14));
        assertEquals(boundary.getPosition(), pointAt(shots.getLast(), 23));
        verify(field, times(6)).hitMonster(eq(owner), eq(boundary), anyLong());
        verify(field).hitMonster(eq(owner), eq(boss), anyLong());
        for (Monster excluded : List.of(mob, lower, outside)) {
            verify(field, never()).hitMonster(eq(owner), eq(excluded), anyLong());
        }
        assertTrue(VSkillRule.QUIVER.ignoresReflection());
    }

    @Test
    void quiverKeepsSixLockedVisualsWithoutHitsAfterTheMonsterLeaves() {
        equipRule(VSkillRule.QUIVER);
        castRule(VSkillRule.QUIVER);
        VSkillCast.ownerAttacked(owner, 3121004, Map.of(789, 1));
        mob.getPosition().translate(400, 0);
        advance(400);
        var arrows = events(VSkillRule.QUIVER, 1);
        assertEquals(6, arrows.size());
        for (var packet : arrows) {
            assertEquals(new Point(-90, 21), pointAt(packet, 14));
            assertEquals(23, packet.limit());
            assertEquals(0, packet.get(22));
        }
        verify(field, never()).hitMonster(eq(owner), eq(mob), anyLong());
    }

    @Test
    void quiverDoesNotSpendOnLostTargetsOrDoubleTriggerAndCancelsPendingArrows() {
        equipRule(VSkillRule.QUIVER);
        castRule(VSkillRule.QUIVER);
        VSkillCast.ownerAttacked(owner, 3121004, Map.of(404, 1));
        advance(100);
        assertEquals(0, phases(1));
        VSkillCast.ownerAttacked(owner, 3121004, Map.of(789, 1));
        time.set(360);
        queue.remove().action().run();
        assertEquals(6, phases(1));
        advance(2099);
        VSkillCast.ownerAttacked(owner, 3121004, Map.of(789, 1));
        advance(2100);
        assertEquals(6, phases(1));
        VSkillCast.ownerAttacked(owner, 3121004, Map.of(789, 1));
        advance(2150);
        assertEquals(8, phases(1));
        VSkillCast.leave(owner);
        advance(4000);
        assertEquals(8, phases(1));
    }

    @Test
    void sixArrowHitsCountOnceEachForAfterimageAndCannotTriggerAnotherBurst() {
        equipRule(VSkillRule.AFTERIMAGE);
        equipRule(VSkillRule.QUIVER);
        when(owner.skillIsCooling(400031020)).thenReturn(true);
        castRule(VSkillRule.QUIVER);
        VSkillCast.ownerAttacked(owner, 3121004, Map.of(789, 8));
        advance(400);
        for (int i = 0; i < 2; i++) VSkillCast.ownerAttacked(owner, 3121004, Map.of(789, 8));
        assertEquals(0, events(VSkillRule.AFTERIMAGE, 0).size());
        VSkillCast.ownerAttacked(owner, 3121004, Map.of(789, 8));
        advance(3100);
        assertEquals(6, events(VSkillRule.AFTERIMAGE, 6).size());
        assertEquals(6, events(VSkillRule.QUIVER, 1).size());
    }

    @Test
    void lateAfterimageTickKeepsPassiveArrowsButDoesNotDoubleFireTheActiveShot() {
        equipRule(VSkillRule.AFTERIMAGE);
        castRule(VSkillRule.AFTERIMAGE);
        time.set(240);
        queue.remove().action().run();
        advance(489);
        assertEquals(1, phases(1));
        advance(490);
        assertEquals(2, phases(1));
        advance(10000);
        long before = phases(1);
        VSkillCast.ownerAttacked(owner, 3121004, Map.of(789, 8));
        advance(11000);
        assertEquals(before, phases(1));
        advance(30100);
        when(owner.skillIsCooling(400031020)).thenReturn(true);
        for (int i = 0; i < 10; i++) VSkillCast.ownerAttacked(owner, 3121004, Map.of(789, 1));
        time.set(30500);
        queue.remove().action().run();
        assertEquals(3, phases(6));
        advance(31100);
        assertEquals(6, phases(6));
    }

    @Test
    void quiverCombinesAttackWithExistingPotentialAndExpiresAtFortySeconds() {
        equipRule(VSkillRule.QUIVER);
        castRule(VSkillRule.QUIVER);
        assertEquals(1.15 * 1.20, VSkillAuras.multiplier(owner, mob, null, false), 1e-6);
        assertEquals(1.15, VSkillAuras.multiplier(owner, mob, null, true), 1e-6);
        var gear = new CombatStatProfile(0, 0, 0, List.of(), 0, 0, 0, 0, 1.0, 50, 0);
        when(owner.getCombatStatProfile()).thenReturn(gear);
        assertEquals(1.15 * 1.70, 1.50 * VSkillAuras.multiplier(owner, mob, null, false), 1e-6);
        VSkillCast.ownerAttacked(owner, 3121004, Map.of(789, 8));
        advance(1);
        // 1000 × 550% × (1 + 50% + 20%) × 115%，逐段取整后再乘 9。
        assertEquals(1_000_000_000L - 10753 * 9, hp.get());
        advance(39999);
        assertTrue(VSkillAuras.multiplier(owner, mob, null, false) > 1);
        time.set(40000);
        assertEquals(1, VSkillAuras.multiplier(owner, mob, null, false));
        assertEquals(1, VSkillAuras.multiplier(owner, mob, null, true));
        advance(40000);
        assertEquals(1, VSkillAuras.multiplier(owner, mob, null, false));
        VSkillCast.ownerAttacked(owner, 3121004, Map.of(789, 8));
        advance(40300);
        assertEquals(6, events(VSkillRule.QUIVER, 1).size());
    }

    @Test
    void aLateExpiryMustNotRemoveASeparateBowBuffOrExtendQuiver() {
        equipRule(VSkillRule.RAIN);
        equipRule(VSkillRule.QUIVER);
        castRule(VSkillRule.RAIN);
        castRule(VSkillRule.QUIVER);
        assertEquals(1.30 * 1.15 * 1.20, VSkillAuras.multiplier(owner, mob, null, false), 1e-6);
        time.set(40000);
        assertEquals(1.30, VSkillAuras.multiplier(owner, mob, null, false), 1e-6);
        VSkillCast.leave(owner);
        assertEquals(1.0, VSkillAuras.multiplier(owner, mob, null, false));
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 1})
    void thunderWallTouchesIceAtExactEdgeEvenOnEmptyGroundAndUsesOriginalAnchor(int sign) {
        equipRule(VSkillRule.ICE_AGE);
        equipRule(VSkillRule.THUNDER_BREAK);
        Point origin = new Point(owner.getPosition());
        castRule(VSkillRule.ICE_AGE);
        when(owner.isFacingLeft()).thenReturn(sign < 0);
        Point wall = new Point(origin.x + sign * 190, origin.y);
        when(owner.getPosition()).thenReturn(wall);
        when(mob.getPosition()).thenReturn(new Point(origin.x - sign * 600, origin.y + 200));
        Monster outside = enemy(790, origin.x - sign * 601, origin.y + 200);
        when(field.getMonsters()).thenReturn(List.of(mob, outside));
        castRule(VSkillRule.THUNDER_BREAK);
        when(owner.getPosition()).thenReturn(new Point(1200, 100));
        advance(299);
        assertEquals(0, phases(1));
        advance(300);
        var first = events(VSkillRule.THUNDER_BREAK, 1).getFirst();
        assertEquals(wall, pointAt(first, 14));
        assertEquals(0, first.get(22));
        advance(510);
        var edge = events(VSkillRule.THUNDER_BREAK, 6).getFirst();
        assertEquals(new Point(origin.x + sign * 390, origin.y), pointAt(edge, 14));
        var pulses = events(VSkillRule.ICE_AGE, 1);
        assertEquals(2, pulses.size());
        assertEquals(origin, pointAt(pulses.getLast(), 14));
        assertEquals(mob.getPosition(), pointAt(pulses.getLast(), 23));
        advance(2000);
        assertEquals(2, events(VSkillRule.ICE_AGE, 1).size());
        assertEquals(7, events(VSkillRule.THUNDER_BREAK, 6).size());
        verify(field, never()).hitMonster(eq(owner), eq(outside), anyLong());
    }

    @Test
    void iceIgnoresOnePixelGapAndSharesExactlyOneCooldownAcrossLightningSources() {
        equipRule(VSkillRule.ICE_AGE);
        equipRule(VSkillRule.THUNDER_BREAK);
        equipRule(VSkillRule.JUPITER);
        castRule(VSkillRule.ICE_AGE);
        when(owner.getPosition()).thenReturn(new Point(404, 21));
        castRule(VSkillRule.THUNDER_BREAK);
        advance(300);
        assertTrue(events(VSkillRule.ICE_AGE, 1).isEmpty());
        advance(510);
        assertEquals(1, events(VSkillRule.ICE_AGE, 1).size());
        register(2221006, 0, 0);
        var thunder = SkillFactory.getSkill(2221006);
        when(thunder.getElement()).thenReturn(org.gms.server.life.Element.LIGHTING);
        advance(540);
        when(owner.getPosition()).thenReturn(new Point(13, 21));
        castRule(VSkillRule.JUPITER);
        advance(609);
        VSkillCast.ownerAttacked(owner, 2221006, Map.of(789, 6));
        assertEquals(1, events(VSkillRule.ICE_AGE, 1).size());
        advance(610);
        VSkillCast.ownerAttacked(owner, 2221006, Map.of(789, 6));
        assertEquals(2, events(VSkillRule.ICE_AGE, 1).size());
        // 第四道雷墙在 930ms，雷球在 960ms，两者共用结构物 100ms 间隔。
        advance(930);
        int before = events(VSkillRule.ICE_AGE, 1).size();
        assertEquals(4, before);
        advance(960);
        assertEquals(1, events(VSkillRule.JUPITER, 1).size());
        assertEquals(before, events(VSkillRule.ICE_AGE, 1).size());
        VSkillCast.leave(owner);
        advance(20000);
        assertEquals(before, events(VSkillRule.ICE_AGE, 1).size());
    }

    @Test
    void jupiterTriggersOnItsFlightEdgeWithoutMonsterAndFollowsOnlyTheAttachedPosition() {
        equipRule(VSkillRule.ICE_AGE);
        equipRule(VSkillRule.JUPITER);
        castRule(VSkillRule.ICE_AGE);
        when(owner.getPosition()).thenReturn(new Point(13 + 240 + 80 + 198, 21));
        when(mob.getPosition()).thenReturn(new Point(-500, 21));
        castRule(VSkillRule.JUPITER);
        advance(419);
        assertEquals(0, phases(1));
        advance(420);
        assertEquals(1, events(VSkillRule.ICE_AGE, 1).size());
        var ball = events(VSkillRule.JUPITER, 1).getFirst();
        assertEquals(0, ball.get(22));
        assertEquals(new Point(333, -9), pointAt(ball, 14));
        when(mob.getPosition()).thenReturn(new Point(160, 21));
        advance(750);
        assertEquals(2, events(VSkillRule.ICE_AGE, 1).size());
        assertEquals(mob.getPosition(), pointAt(events(VSkillRule.JUPITER, 1).getLast(), 23));
        when(mob.getPosition()).thenReturn(new Point(550, 21));
        advance(1080);
        when(mob.getPosition()).thenReturn(new Point(-550, 21));
        advance(1410);
        assertEquals(2, events(VSkillRule.ICE_AGE, 1).size());
        assertEquals(4, events(VSkillRule.JUPITER, 1).size());
        VSkillCast.leave(owner);
        advance(41000);
        assertEquals(4, events(VSkillRule.JUPITER, 1).size());
    }

    @Test
    void delayedWallCallbackStillStartsAtTheCasterAndTravelsAllSevenSteps() {
        equipRule(VSkillRule.THUNDER_BREAK);
        castRule(VSkillRule.THUNDER_BREAK);
        time.set(750);
        queue.remove().action().run();
        assertEquals(owner.getPosition(), pointAt(events(VSkillRule.THUNDER_BREAK, 1).getFirst(), 14));
        assertEquals(2, events(VSkillRule.THUNDER_BREAK, 6).size());
        advance(1770);
        var steps = events(VSkillRule.THUNDER_BREAK, 6);
        assertEquals(7, steps.size());
        for (int i = 0; i < 7; i++) {
            assertEquals(new Point(13 - 200 * (i + 1), 21), pointAt(steps.get(i), 14));
        }
    }

    @Test
    void attachedOrbSurvivesATemporaryImmunityButCannotAttachBeforeFirstContact() {
        equipRule(VSkillRule.JUPITER);
        when(mob.isBuffed(MonsterStatus.MAGIC_IMMUNITY)).thenReturn(true);
        castRule(VSkillRule.JUPITER);
        advance(420);
        assertEquals(1, VSkillAuras.multiplier(owner, mob, Element.LIGHTING, true));
        when(mob.isBuffed(MonsterStatus.MAGIC_IMMUNITY)).thenReturn(false);
        advance(750);
        assertEquals(1.12, VSkillAuras.multiplier(owner, mob, Element.LIGHTING, true), 1e-6);
        when(mob.isBuffed(MonsterStatus.MAGIC_IMMUNITY)).thenReturn(true);
        advance(1080);
        when(mob.isBuffed(MonsterStatus.MAGIC_IMMUNITY)).thenReturn(false);
        assertEquals(1.12, VSkillAuras.multiplier(owner, mob, Element.LIGHTING, true), 1e-6);
        advance(1410);
        verify(field, times(2)).hitMonster(owner, mob, 8710L * 8);
    }

    @Test
    void orbDropsRemovedTargetAtOnceEvenIfItsOidIsReused() {
        equipRule(VSkillRule.JUPITER);
        castRule(VSkillRule.JUPITER);
        advance(420);
        var replacement = enemy(789, -180, 21);
        when(field.getMonsters()).thenReturn(List.of(replacement));
        assertEquals(1, VSkillAuras.multiplier(owner, mob, Element.LIGHTING, true));
        assertEquals(1, VSkillAuras.multiplier(owner, replacement, Element.LIGHTING, true));
        advance(750);
        assertEquals(1.12, VSkillAuras.multiplier(owner, replacement, Element.LIGHTING, true), 1e-6);
        assertEquals(replacement.getPosition(), pointAt(events(VSkillRule.JUPITER, 1).getLast(), 14));
        when(replacement.isAlive()).thenReturn(false);
        assertEquals(1, VSkillAuras.multiplier(owner, replacement, Element.LIGHTING, true));
    }

    @Test
    void orbBoostHasAnAbsoluteLifetimeEvenWhenTheTimerIsStalled() {
        equipRule(VSkillRule.JUPITER);
        castRule(VSkillRule.JUPITER);
        advance(420);
        time.set(39999);
        assertEquals(1.12, VSkillAuras.multiplier(owner, mob, Element.LIGHTING, true), 1e-6);
        time.set(40000);
        assertEquals(1, VSkillAuras.multiplier(owner, mob, Element.LIGHTING, true));
    }

    @Test
    void jupiterIgnoresItsOwnChargeButIncreasesTheWallAndNotTheSplashVictim() {
        equipRule(VSkillRule.JUPITER);
        equipRule(VSkillRule.THUNDER_BREAK);
        var other = enemy(791, -400, 21);
        when(field.getMonsters()).thenReturn(List.of(mob, other));
        castRule(VSkillRule.JUPITER);
        advance(420);
        for (int id : new int[]{400021094, 400021112, 2241503, 2241504}) {
            assertEquals(1, VSkillAuras.multiplier(owner, mob, Element.LIGHTING, true, id));
        }
        assertEquals(1, VSkillAuras.multiplier(owner, other, Element.LIGHTING, true));
        assertEquals(1, VSkillAuras.multiplier(owner, mob, Element.ICE, true));
        assertEquals(1, VSkillAuras.multiplier(mock(Character.class), mob, Element.LIGHTING, true));
        castRule(VSkillRule.THUNDER_BREAK);
        advance(750);
        verify(field, times(2)).hitMonster(owner, mob, 8710L * 8);
        verify(field).hitMonster(owner, mob, 9632L * 15);
        verify(field, times(2)).hitMonster(owner, other, 5130L * 4);
    }

    @Test
    void jupiterLastShockStopsChargeAndRefundsOnlyUnusedSuccessfulHits() {
        equipRule(VSkillRule.JUPITER);
        castRule(VSkillRule.JUPITER);
        advance(420 + 29 * 330 - 1);
        assertEquals(1.12, VSkillAuras.multiplier(owner, mob, Element.LIGHTING, true), 1e-6);
        advance(420 + 29 * 330);
        assertEquals(1, VSkillAuras.multiplier(owner, mob, Element.LIGHTING, true));
        verify(field, times(30)).hitMonster(owner, mob, 8710L * 8);
        verify(owner).addCooldown(eq(400021094), anyLong(), eq(120000L - 9990L));
    }

    @Test
    void magazineSamplesDirectionAtEachPaidBurstAndKeepsAllFourShots() {
        equipRule(VSkillRule.MAGAZINE);
        when(owner.applyHpMpChange(0, 0, -150)).thenReturn(true);
        when(mob.getPosition()).thenReturn(new Point(-287, 21));
        var right = enemy(790, 313, 21);
        when(field.getMonsters()).thenReturn(List.of(mob, right));
        castRule(VSkillRule.MAGAZINE);
        when(owner.isFacingLeft()).thenReturn(false);
        castRule(VSkillRule.MAGAZINE);
        advance(90);
        when(owner.isFacingLeft()).thenReturn(true);
        advance(419);
        castRule(VSkillRule.MAGAZINE);
        advance(420);
        castRule(VSkillRule.MAGAZINE);
        advance(690);
        var shots = events(VSkillRule.MAGAZINE, 1);
        assertEquals(8, shots.size());
        for (int i = 0; i < 8; i++) {
            assertEquals(i < 4 ? 0 : 1, shots.get(i).get(13));
            assertEquals(i < 4 ? right.getPosition() : mob.getPosition(), pointAt(shots.get(i), 23));
        }
        verify(owner, times(2)).applyHpMpChange(0, 0, -150);
    }

    @Test
    void instinctComboUsesTheTriggerFacingForAllStagesAndTheNextComboCanReverse() {
        equipRule(VSkillRule.INSTINCT);
        when(owner.getSkillLevel(1121008)).thenReturn(30);
        when(owner.getBuffedValue(BuffStat.COMBO)).thenReturn(5);
        when(mob.getPosition()).thenReturn(new Point(-287, 21));
        var right = enemy(790, 313, 21);
        when(field.getMonsters()).thenReturn(List.of(mob, right));
        castRule(VSkillRule.INSTINCT);
        when(owner.isFacingLeft()).thenReturn(false);
        VSkillCast.ownerAttacked(owner, 1121008, Map.of(790, 1));
        advance(1);
        when(owner.isFacingLeft()).thenReturn(true);
        advance(360);
        VSkillCast.ownerAttacked(owner, 1121008, Map.of(789, 1));
        advance(600);
        for (int phase : new int[]{1, 6, 7}) {
            var hits = events(VSkillRule.INSTINCT, phase);
            assertEquals(2, hits.size());
            assertEquals(0, hits.getFirst().get(13));
            assertEquals(right.getPosition(), pointAt(hits.getFirst(), 23));
            assertEquals(1, hits.getLast().get(13));
            assertEquals(mob.getPosition(), pointAt(hits.getLast(), 23));
        }
    }

    @Test
    void eachSpreadUsesTheFacingOfItsThrowRatherThanTheStartOfTheBuff() {
        equipRule(VSkillRule.SPREAD);
        when(mob.getPosition()).thenReturn(new Point(-287, 21));
        var right = enemy(790, 313, 21);
        when(field.getMonsters()).thenReturn(List.of(mob, right));
        castRule(VSkillRule.SPREAD);
        when(owner.isFacingLeft()).thenReturn(false);
        VSkillCast.ownerAttacked(owner, 4121007, Map.of(790, 3));
        when(owner.isFacingLeft()).thenReturn(true);
        VSkillCast.ownerAttacked(owner, 4121007, Map.of(789, 3));
        var fans = events(VSkillRule.SPREAD, 1);
        assertEquals(4, fans.size());
        for (int i = 0; i < 4; i++) {
            assertEquals(i < 2 ? 0 : 1, fans.get(i).get(13));
            assertEquals(i < 2 ? 263 : -237, pointAt(fans.get(i), 14).x);
            assertEquals(i < 2 ? right.getPosition() : mob.getPosition(), pointAt(fans.get(i), 23));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void lightningSkipsTargetsLostToAnotherPlayerAndNeverRedirectsToTheCaster(boolean passive) {
        equipRule(VSkillRule.LIGHTNING);
        when(owner.skillIsCooling(400051007)).thenReturn(passive);
        castRule(VSkillRule.LIGHTNING);
        var nearCaster = enemy(790, 15, 21);
        var survivor = enemy(791, 913, 21);
        when(mob.isAlive()).thenReturn(false);
        when(field.getMonsters()).thenReturn(List.of(nearCaster, mob, survivor));
        VSkillCast.ownerAttacked(owner, 0, Map.of(789, 1));
        assertEquals(0, phases(1) + phases(6));
        var hits = new LinkedHashMap<Integer, Integer>();
        hits.put(789, 1);
        hits.put(791, 1);
        VSkillCast.ownerAttacked(owner, 0, hits);
        var chain = events(VSkillRule.LIGHTNING, passive ? 1 : 6);
        assertEquals(1, chain.size());
        assertEquals(survivor.getPosition(), pointAt(chain.getFirst(), 23));
        verify(field, never()).hitMonster(eq(owner), eq(nearCaster), anyLong());
    }

    @Test
    void magazinePreservesBothBurstsDuringStallAndWontChargeForATruncatedOne() {
        equipRule(VSkillRule.MAGAZINE);
        when(owner.applyHpMpChange(0, 0, -150)).thenReturn(true);
        when(mob.getPosition()).thenReturn(new Point(-287, 21));
        var right = enemy(790, 313, 21);
        when(field.getMonsters()).thenReturn(List.of(mob, right));
        castRule(VSkillRule.MAGAZINE);
        when(owner.isFacingLeft()).thenReturn(false);
        castRule(VSkillRule.MAGAZINE);
        time.set(420);
        when(owner.isFacingLeft()).thenReturn(true);
        castRule(VSkillRule.MAGAZINE);
        time.set(690);
        while (!queue.isEmpty() && queue.peek().at() <= time.get()) queue.remove().action().run();
        var shots = events(VSkillRule.MAGAZINE, 1);
        assertEquals(8, shots.size());
        for (int i = 0; i < 8; i++) {
            assertEquals(i < 4 ? right.getPosition() : mob.getPosition(), pointAt(shots.get(i), 23));
        }
        advance(59730);
        castRule(VSkillRule.MAGAZINE);
        advance(59999);
        castRule(VSkillRule.MAGAZINE);
        verify(owner, times(2)).applyHpMpChange(0, 0, -150);
    }

    @Test
    void magazineKeepsTheLastShotWhenPaymentTakesOneMillisecond() {
        equipRule(VSkillRule.MAGAZINE);
        when(mob.getPosition()).thenReturn(new Point(-287, 21));
        castRule(VSkillRule.MAGAZINE);
        when(owner.isFacingLeft()).thenReturn(true);
        when(owner.applyHpMpChange(0, 0, -150)).thenAnswer(call -> {
            time.incrementAndGet();
            return true;
        });
        advance(59729);
        castRule(VSkillRule.MAGAZINE);
        advance(59999);
        verify(owner).applyHpMpChange(0, 0, -150);
        assertEquals(4, events(VSkillRule.MAGAZINE, 1).size());
    }

    private Character unityMember(int id, Job job, Point point) {
        var ally = mock(Character.class);
        when(ally.getId()).thenReturn(id);
        when(ally.getJob()).thenReturn(job);
        when(ally.getPartyId()).thenReturn(2);
        when(ally.isAlive()).thenReturn(true);
        when(ally.isLoggedInWorld()).thenReturn(true);
        when(ally.getMap()).thenReturn(field);
        when(ally.getPosition()).thenReturn(point);
        when(field.getCharacterById(id)).thenReturn(ally);
        return ally;
    }

    @Test
    void unityRefreshesAtHalfSecondsAndAttacksFromTheCurrentAllyPosition() {
        equipRule(VSkillRule.UNITY);
        var ally = unityMember(603, Job.HERO, new Point(2514, 1521));
        when(owner.getPartyId()).thenReturn(2);
        when(owner.getPartyMembersOnSameMap()).thenReturn(List.of(owner, ally));
        learn(1221009, 20);
        castRule(VSkillRule.UNITY);
        when(ally.getPosition()).thenReturn(new Point(2513, 1521));
        advance(499);
        assertEquals(0, phases(6));
        advance(500);
        assertEquals(new Point(2513, 1521), pointAt(events(VSkillRule.UNITY, 6).getFirst(), 23));
        when(ally.getPosition()).thenReturn(new Point(750, 100));
        VSkillCast.ownerAttacked(owner, 1221009, Map.of(789, 1));
        assertEquals(new Point(750, 100), pointAt(events(VSkillRule.UNITY, 1).getFirst(), 14));
        advance(1500);
        assertEquals(1, phases(6));
        when(ally.getPosition()).thenReturn(new Point(750, -1480));
        VSkillCast.ownerAttacked(owner, 1221009, Map.of(789, 1));
        assertEquals(1, phases(1));
        advance(2000);
        when(ally.getPosition()).thenReturn(new Point(-2487, -1479));
        advance(2500);
        assertEquals(2, phases(6));
    }

    @Test
    void unityRejectsThePaladinLineAndReleasesDepartingMembers() {
        equipRule(VSkillRule.UNITY);
        when(owner.getPartyId()).thenReturn(2);
        var paladin = unityMember(601, Job.PALADIN, new Point(50, 21));
        var page = unityMember(602, Job.PAGE, new Point(100, 21));
        var knight = unityMember(603, Job.WHITEKNIGHT, new Point(150, 21));
        var hero = unityMember(604, Job.HERO, new Point(200, 21));
        var archer = unityMember(605, Job.BOWMASTER, new Point(300, 21));
        when(archer.isChangingMaps()).thenReturn(true);
        when(owner.getPartyMembersOnSameMap()).thenReturn(List.of(owner, paladin, page, knight, hero, archer));
        castRule(VSkillRule.UNITY);
        assertEquals(hero.getPosition(), pointAt(events(VSkillRule.UNITY, 6).getFirst(), 23));
        when(field.getCharacterById(604)).thenReturn(null);
        when(archer.isChangingMaps()).thenReturn(false);
        advance(500);
        assertEquals(archer.getPosition(), pointAt(events(VSkillRule.UNITY, 6).getLast(), 23));
        assertEquals(2, phases(6));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void unityClaimsEachAllyOnceAndFreesThemOnLeaveOrExpiry(boolean leave) {
        equipRule(VSkillRule.UNITY);
        when(owner.getPartyId()).thenReturn(2);
        var ally = unityMember(611, Job.HERO, new Point(90, 21));
        var other = unityMember(612, Job.PALADIN, new Point(-150, 21));
        when(owner.getPartyMembersOnSameMap()).thenReturn(List.of(owner, ally, other));
        when(other.getPartyMembersOnSameMap()).thenReturn(List.of(other, ally, owner));
        var rival = new VSkillUnity(other, field, time::get, 60000);
        castRule(VSkillRule.UNITY);
        try {
            advance(29999);
            assertEquals(1, phases(6));
            assertNull(rival.refresh());
            if (leave) VSkillCast.leave(owner);
            else advance(30000);
            assertEquals(ally.getPosition(), rival.refresh());
            assertNull(rival.refresh());
            assertEquals(ally.getPosition(), rival.current());
        } finally {
            rival.release();
        }
    }

    @Test
    void unityReclaimsAnExpiredPairBeforeTheOldCleanupRuns() {
        equipRule(VSkillRule.UNITY);
        when(owner.getPartyId()).thenReturn(2);
        var ally = unityMember(611, Job.HERO, new Point(90, 21));
        var other = unityMember(612, Job.PALADIN, new Point(-150, 21));
        when(owner.getPartyMembersOnSameMap()).thenReturn(List.of(owner, ally));
        when(other.getPartyMembersOnSameMap()).thenReturn(List.of(other, ally));
        var rival = new VSkillUnity(other, field, time::get, 60000);
        castRule(VSkillRule.UNITY);
        try {
            time.set(29999);
            assertNull(rival.refresh());
            time.set(30000);
            assertEquals(ally.getPosition(), rival.refresh());
            VSkillCast.leave(owner);
            assertEquals(ally.getPosition(), rival.current());
            assertNull(rival.refresh());
        } finally {
            rival.release();
        }
    }
}
