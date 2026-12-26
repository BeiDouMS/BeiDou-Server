package org.gms.net.server.channel.handlers;

import org.gms.client.CannoneerSlumber;
import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.server.StatEffect;
import org.gms.client.status.MonsterStatus;
import org.gms.combat.element.ElementalConfig;
import org.gms.combat.element.ElementalEnchantService;
import org.gms.combat.element.ElementalSnapshot;
import org.gms.combat.stat.CombatStatProfile;
import org.gms.constants.skills.Aran;
import org.gms.constants.skills.Paladin;
import org.gms.server.VSkillAuras;
import org.gms.server.VSkillCast;
import org.gms.server.life.*;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineHitFeedback;
import org.gms.server.weather.WeatherElementDamage;
import org.gms.server.weather.WeatherMapVisibility;
import org.gms.service.VCoreEvents;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;

import java.awt.Point;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

import static org.gms.net.server.channel.handlers.AbstractDealDamageHandler.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OrdinaryHitSettlementTest {
    private final Character owner = mock(Character.class);
    private final MapleMap map = mock(MapleMap.class);
    private final Monster mob = mock(Monster.class);
    private final AtomicLong hp = new AtomicLong(1_000);
    private final List<Long> requests = new ArrayList<>();

    @BeforeEach void prepare() {
        OfflineHitFeedback.install(map);
        when(owner.isAlive()).thenReturn(true);
        when(owner.cannonSlumber()).thenReturn(new CannoneerSlumber());
        // 083 中不存在的 Buff 以 null 表示。Mockito 对 Integer 的默认返回 0 会误判已激活。
        when(owner.getBuffedValue(any(org.gms.client.BuffStat.class))).thenReturn(null);
        when(owner.getId()).thenReturn(7);
        when(owner.getJob()).thenReturn(Job.BEGINNER);
        when(owner.getPosition()).thenReturn(new Point(90, 120));
        when(owner.getMap()).thenReturn(map);
        when(owner.computeEffectiveDamageCap()).thenReturn(10_000L);
        when(map.getCharacterById(7)).thenReturn(owner);
        when(map.getMonsterByOid(9)).thenReturn(mob);
        when(mob.getObjectId()).thenReturn(9);
        var stats = mock(MonsterStats.class);
        when(stats.hasBbox()).thenReturn(true);
        when(mob.getStats()).thenReturn(stats);
        when(mob.getPosition()).thenReturn(new Point(95, 120));
        when(mob.getHp()).thenAnswer(i -> hp.get());
        when(mob.isAlive()).thenAnswer(i -> hp.get() > 0);
        when(mob.getElementalEffectiveness(any())).thenReturn(ElementalEffectiveness.WEAK);
        when(map.hitMonster(eq(owner), eq(mob), anyLong())).thenAnswer(call -> apply(call.getArgument(2), 0));
        when(map.hitMonster(eq(owner), eq(mob), anyLong(), eq(true))).thenAnswer(call -> apply(call.getArgument(2), 1));
    }

    private MonsterHit apply(long amount, int floor) {
        requests.add(amount);
        long before = hp.getAndUpdate(old -> Math.max(floor, old - amount));
        return MonsterHit.applied(before - hp.get(), hp.get() == 0);
    }

    @Test void gainRoundsPerLineAndNeverMultipliesImmunityOrExceedsCap() {
        assertEquals(0, auraGain(0, 1.4, 100));
        assertEquals(0, auraGain(1, 1.8, 100));
        assertEquals(0, auraGain(11, Double.NaN, 100));
        assertEquals(6, auraGain(11, 1.5, 100));
        assertEquals(2, auraGain(98, 1.5, 100));
        assertEquals(0, auraGain(101, 1.5, 100));
    }

    @Test void overkillOnlyCountsRemovedHpAndDeadMobCannotReceiveAnotherHit() {
        assertEquals(1_000, settle(owner, map, mob, 1_500));
        assertEquals(0, settle(owner, map, mob, 10));
        assertEquals(List.of(1_500L), requests);
    }

    @Test void staleOrInvulnerableTargetNeverCounts() {
        doReturn(MonsterHit.BLOCKED).when(map).hitMonster(owner, mob, 100L);
        assertEquals(0, settle(owner, map, mob, 100));
        when(map.getMonsterByOid(9)).thenReturn(mock(Monster.class));
        assertEquals(0, settle(owner, map, mob, 30));
        assertTrue(requests.isEmpty());
    }

    private void attack(boolean magic, long... values) {
        AttackInfo info = new AttackInfo();
        info.numAttacked = 1;
        info.numDamage = values.length;
        info.magic = magic;
        info.allDamage = new LinkedHashMap<>();
        info.allDamage.put(9, Arrays.stream(values).boxed().toList());
        mock(AbstractDealDamageHandler.class, CALLS_REAL_METHODS).applyAttack(info, owner, values.length);
    }

    @Test void physicalAndMagicCountersReflectOnceEvenWhenTheSameBuffGrantsImmunity() {
        var type = MobSkillType.PHYSICAL_AND_MAGIC_COUNTER;
        var buff = mock(MobSkill.class);
        when(buff.getType()).thenReturn(type);
        when(buff.getX()).thenReturn(17);
        when(buff.getY()).thenReturn(18);
        when(mob.getSkills()).thenReturn(Set.of(new MobSkillId(type, 1), new MobSkillId(type, 2)));
        for (var status : List.of(MonsterStatus.WEAPON_IMMUNITY, MonsterStatus.MAGIC_IMMUNITY,
                MonsterStatus.WEAPON_REFLECT, MonsterStatus.MAGIC_REFLECT)) when(mob.isBuffed(status)).thenReturn(true);
        var active = mock(org.gms.client.status.MonsterStatusEffect.class);
        when(active.getMobSkill()).thenReturn(buff);
        when(mob.getStati(MonsterStatus.WEAPON_REFLECT)).thenReturn(active);
        when(mob.getStati(MonsterStatus.MAGIC_REFLECT)).thenReturn(active);
        try (var packet = mockStatic(PacketCreator.class);
             var cast = mockStatic(VSkillCast.class);
             var auras = mockStatic(VSkillAuras.class);
             var events = mockStatic(VCoreEvents.class)) {
            attack(false, 100, -20, 0);
            attack(true, 5, 15, -80);
            attack(false, 0, 0);
            assertEquals(List.of(2L, 3L, 0L), requests);
            verify(owner).addHP(-17);
            verify(owner).addHP(-18);
            events.verifyNoInteractions();
            cast.verifyNoInteractions();
            auras.verifyNoInteractions();
        }
    }

    @Test void activeMagicCounterUsesXAndDelayedPhysicalCounterOnlyReflectsOnce() {
        var counter = mock(MobSkill.class);
        var active = mock(org.gms.client.status.MonsterStatusEffect.class);
        when(active.getMobSkill()).thenReturn(counter);
        when(counter.getType()).thenReturn(MobSkillType.MAGIC_COUNTER);
        when(counter.getX()).thenReturn(29);
        when(mob.isBuffed(MonsterStatus.MAGIC_REFLECT)).thenReturn(true);
        when(mob.getStati(MonsterStatus.MAGIC_REFLECT)).thenReturn(active);
        try (var packet = mockStatic(PacketCreator.class)) {
            assertEquals(29, reflectOnce(owner, map, mob, true));
            when(mob.isBuffed(MonsterStatus.WEAPON_IMMUNITY)).thenReturn(true);
            when(mob.isBuffed(MonsterStatus.WEAPON_REFLECT)).thenReturn(true);
            when(mob.getStati(MonsterStatus.WEAPON_REFLECT)).thenReturn(active);
            when(counter.getType()).thenReturn(MobSkillType.PHYSICAL_COUNTER);
            landDelayed(owner, map, Paladin.HEAVENS_HAMMER, Collections.nCopies(2, new PendingVHit(mob, 0)));
            verify(owner, times(2)).addHP(-29);
            assertTrue(requests.isEmpty());
        }
    }

    @Test void hammerLeavesOneHpAtLandingAndDoesNotReplayAfterMapChange() {
        var hits = Collections.nCopies(2, new PendingVHit(mob, 0));
        try (var packet = mockStatic(PacketCreator.class);
             var cast = mockStatic(VSkillCast.class);
             var events = mockStatic(VCoreEvents.class)) {
            hp.set(37);
            landDelayed(owner, map, Paladin.HEAVENS_HAMMER, hits);
            assertEquals(1, hp.get());
            verify(owner).dptOnDamage(Paladin.HEAVENS_HAMMER, 36L);
            when(owner.isChangingMaps()).thenReturn(true);
            landDelayed(owner, map, Aran.COMBO_TEMPEST, hits);
            assertEquals(List.of(36L), requests);
            var actual = Map.of(9, 1);
            cast.verify(() -> VSkillCast.ownerAttacked(owner, Paladin.HEAVENS_HAMMER, actual));
            events.verify(() -> VCoreEvents.attack(owner, actual));
            events.verify(() -> VCoreEvents.skill(owner));
            events.verifyNoMoreInteractions();
        }
    }

    @Test void tempestFinishesOrdinaryTargetsAndUsesCustomDamageForBosses() {
        try (var packet = mockStatic(PacketCreator.class);
             var cast = mockStatic(VSkillCast.class);
             var events = mockStatic(VCoreEvents.class)) {
            var hits = List.of(new PendingVHit(mob, 16));
            when(mob.isBoss()).thenReturn(true, false);
            landDelayed(owner, map, Aran.COMBO_TEMPEST, hits);
            landDelayed(owner, map, Aran.COMBO_TEMPEST, hits);
            assertEquals(List.of(16L, 984L), requests);
            assertEquals(0, hp.get());
        }
    }

    @Test void lightningAttackPreservesSkillIdForConductivityExclusions() {
        int source = 2241503;
        var skill = mock(Skill.class);
        var effect = mock(StatEffect.class);
        when(skill.getId()).thenReturn(source);
        when(skill.getElement()).thenReturn(Element.LIGHTING);
        when(effect.getFixDamage()).thenReturn(-1);
        when(effect.getMobCount(owner)).thenReturn(1);
        when(effect.applyTo(owner)).thenReturn(true);
        AttackInfo info = spy(new AttackInfo());
        info.skill = source;
        info.numAttacked = info.numDamage = 1;
        info.magic = true;
        info.allDamage = Map.of(9, List.of(100L));
        doReturn(effect).when(info).getAttackEffect(owner, skill);
        when(owner.getCombatStatProfile()).thenReturn(CombatStatProfile.EMPTY);
        try (var packet = mockStatic(PacketCreator.class);
             var cast = mockStatic(VSkillCast.class);
             var events = mockStatic(VCoreEvents.class);
             var config = mockStatic(ElementalEnchantService.class);
             var sky = mockStatic(WeatherMapVisibility.class);
             var weather = mockStatic(WeatherElementDamage.class, call ->
                     call.getMethod().getReturnType() == double.class ? 1.0 : Answers.RETURNS_DEFAULTS.answer(call));
             var factory = mockStatic(SkillFactory.class);
             var auras = mockStatic(VSkillAuras.class)) {
            factory.when(() -> SkillFactory.getSkill(source)).thenReturn(skill);
            auras.when(() -> VSkillAuras.multiplier(owner, mob, Element.LIGHTING, true, source)).thenReturn(1.0);
            mock(AbstractDealDamageHandler.class, CALLS_REAL_METHODS).applyAttack(info, owner, 1);
            auras.verify(() -> VSkillAuras.multiplier(owner, mob, Element.LIGHTING, true, source));
            assertEquals(List.of(100L), requests);
        }
    }

    @Test void onlyActualPositiveLinesDriveTheCoreAndAuraIsConsumedOncePerTarget() {
        when(owner.getCombatStatProfile()).thenReturn(CombatStatProfile.EMPTY);
        try (var packet = mockStatic(PacketCreator.class);
             var cast = mockStatic(VSkillCast.class);
             var events = mockStatic(VCoreEvents.class);
             var config = mockStatic(ElementalEnchantService.class);
             var sky = mockStatic(WeatherMapVisibility.class);
             var weather = mockStatic(WeatherElementDamage.class, call ->
                     call.getMethod().getReturnType() == double.class ? 1.0 : Answers.RETURNS_DEFAULTS.answer(call));
             var auras = mockStatic(VSkillAuras.class)) {
            auras.when(() -> VSkillAuras.multiplier(owner, mob, Element.NEUTRAL, false, 0)).thenReturn(1.5);
            attack(false, 100, -11, 0);
            attack(false, 0);
            assertEquals(List.of(167L, 0L), requests);
            verify(owner).dptOnDamage(0, 167L);
            auras.verify(() -> VSkillAuras.multiplier(owner, mob, Element.NEUTRAL, false, 0));
            cast.verify(() -> VSkillCast.ownerAttacked(owner, 0, Map.of(9, 2)));
            events.verify(() -> VCoreEvents.attack(owner, Map.of(9, 2)));
            events.verifyNoMoreInteractions();
        }
    }

    @Test void mainMultiplierIsRemovedOnceAndLethalBonusStopsFurtherProcessing() {
        var defaults = ElementalConfig.defaults();
        var service = mock(ElementalEnchantService.class);
        when(service.getSnapshot(owner)).thenReturn(ElementalSnapshot.builder().activeElem((byte) 1).build());
        try (var packet = mockStatic(PacketCreator.class);
             var providers = mockStatic(ElementalEnchantService.class);
             var config = mockStatic(ElementalConfig.class)) {
            config.when(ElementalConfig::load).thenReturn(defaults);
            providers.when(ElementalEnchantService::getInstance).thenReturn(service);
            // 已结算的 150 火弱点主段，先还原基数 100，再算追伤并取整。
            assertEquals(26, applyElementalBonusDamage(owner, mob, map, 10, Element.FIRE, 150));
            when(owner.computeEffectiveDamageCap()).thenReturn(20L);
            assertEquals(20, applyElementalBonusDamage(owner, mob, map, 10, Element.FIRE, 150));
            hp.set(6);
            assertEquals(6, applyElementalBonusDamage(owner, mob, map, 10, Element.FIRE, 150));
            assertEquals(0, applyElementalBonusDamage(owner, mob, map, 10, Element.FIRE, 150));
            assertEquals(List.of(26L, 20L, 20L), requests);
        }
    }
}
