package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.client.status.MonsterStatus;
import org.gms.client.status.MonsterStatusEffect;
import org.gms.manager.ServerManager;
import org.gms.model.pojo.SkillEntry;
import org.gms.property.ServiceProperty;
import org.gms.net.server.channel.Channel;
import org.gms.net.server.services.task.channel.MobStatusService;
import org.gms.net.server.services.type.ChannelServices;
import org.gms.server.life.Element;
import org.gms.server.life.MobSkill;
import org.gms.server.life.MobSkillId;
import org.gms.server.life.MobSkillType;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterHit;
import org.gms.server.life.MonsterStats;
import org.gms.server.maps.MapleMap;
import org.gms.service.VCoreEvents;
import org.gms.support.OfflineGameContext;
import org.gms.support.OfflineHitFeedback;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationContext;

import java.awt.Point;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class FrostStacksTest {
    private final MapleMap field = mock(MapleMap.class);
    private final Character owner = mock(Character.class);
    private final Skill beam = new Skill(2201004);
    private final SkillEntry learned = new SkillEntry((byte) 1, 30, -1);
    private Monster mob;

    @BeforeEach void setup() {
        when(owner.getMap()).thenReturn(field);
        when(owner.isAlive()).thenReturn(true);
        when(owner.getJob()).thenReturn(Job.IL_ARCHMAGE);
        when(owner.getEditableSkills()).thenReturn(Map.of(beam, learned));
        mob = enemy(77);
    }

    private Monster enemy(int id) {
        var monster = mock(Monster.class);
        when(monster.isAlive()).thenReturn(true);
        when(monster.getObjectId()).thenReturn(id);
        when(monster.getPosition()).thenReturn(new Point(30, 0));
        when(monster.getStats()).thenReturn(mock(MonsterStats.class));
        when(field.getMonsterByOid(id)).thenReturn(monster);
        return monster;
    }

    private FrostStacks ice() {
        return FrostStacks.attack(owner, 2201004, Element.ICE, true);
    }

    private FrostStacks.Hit bolt(long now) {
        // 无消层的倍率观察，避免测试逻辑预留下一击要消耗的层。
        return FrostStacks.attack(owner, 2221006, Element.LIGHTING, true, false, false).target(mob, field, now);
    }

    @Test void concurrentOrdinaryAndVLightningClaimTheLastLayerOnlyOnce() throws Exception {
        ice().target(mob, field, 1).landed(1);
        var shared = new CyclicBarrier(2);
        var ordinary = FrostStacks.attack(owner, 2221006, Element.LIGHTING, true);
        var wall = FrostStacks.attack(owner, 400021030, Element.LIGHTING, true);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> race(ordinary, shared));
            var second = pool.submit(() -> race(wall, shared));
            var left = first.get(20, TimeUnit.SECONDS);
            var right = second.get(20, TimeUnit.SECONDS);
            assertEquals(2.01, left + right, 1e-9);
            assertTrue(left == 1.0 || right == 1.0);
        }
        assertEquals(1.0, bolt(3).finalMultiplier());
    }

    private double race(FrostStacks attack, CyclicBarrier shared) throws Exception {
        try (var hit = attack.target(mob, field, 2)) {
            shared.await(10, TimeUnit.SECONDS);
            hit.landed(2);
            return hit.finalMultiplier();
        }
    }

    @Test void failedHitRollsBackExactlyOnceAndLateReceiptCannotConsumeNewLayers() {
        ice().target(mob, field, 0).landed(0);
        var lightning = FrostStacks.attack(owner, 2221006, Element.LIGHTING, true);
        var failed = lightning.target(mob, field, 1);
        assertEquals(1.0, bolt(2).finalMultiplier());
        failed.close();
        failed.close();
        failed.landed(3);
        assertEquals(1.01, bolt(4).finalMultiplier());
        try (var late = lightning.target(mob, field, 19_999)) {
            ice().target(mob, field, 20_000).landed(20_000);
            late.landed(20_001);
            assertEquals(1.01, bolt(20_002).finalMultiplier());
        }
    }

    @Test void permanentBeamRequiredAndNeitherCharacterNorOidCanBorrowStacks() {
        when(owner.getJob()).thenReturn(Job.FP_ARCHMAGE);
        assertSame(FrostStacks.Hit.NONE, ice().target(mob, field));
        when(owner.getJob()).thenReturn(Job.IL_WIZARD);
        learned.expiration = System.currentTimeMillis() + 60_000;
        assertSame(FrostStacks.Hit.NONE, ice().target(mob, field));
        learned.expiration = -1;
        learned.skillLevel = 0;
        assertSame(FrostStacks.Hit.NONE, ice().target(mob, field));
        learned.skillLevel = 1;
        ice().target(mob, field, 10).landed(10);
        assertEquals(1.01, bolt(20).finalMultiplier());
        var peer = mock(Character.class);
        when(peer.getJob()).thenReturn(Job.IL_ARCHMAGE);
        when(peer.getMap()).thenReturn(field);
        when(peer.isAlive()).thenReturn(true);
        when(peer.getEditableSkills()).thenReturn(Map.of(beam, learned));
        assertEquals(1, FrostStacks.attack(peer, 2221006, Element.LIGHTING, true)
                .target(mob, field, 20).finalMultiplier());
        var pending = ice().target(mob, field, 10);
        mob = enemy(77);
        pending.landed(20);
        assertEquals(1, bolt(30).finalMultiplier());
        pending = ice().target(mob, field, 40);
        when(owner.getMap()).thenReturn(mock(MapleMap.class));
        pending.landed(45);
        when(owner.getMap()).thenReturn(field);
        assertEquals(1, bolt(50).finalMultiplier());
    }

    @Test void absoluteExpiryFiveLayerLimitAndActiveFuryOnly() {
        when(owner.getEditableSkills()).thenReturn(Map.of(beam, learned, new Skill(2220015), learned,
                new Skill(2221054), learned));
        for (int i = 0; i < 8; i++) ice().target(mob, field, 0).landed(0);
        assertEquals(1.05, bolt(19_999).finalMultiplier());
        assertEquals(0.10, bolt(19_999).extraCrit());
        assertEquals(1.0, bolt(20_000).finalMultiplier());
        when(owner.hasActiveBuff(2221054)).thenReturn(true);
        ice().target(mob, field, 21_000).landed(21_000);
        assertEquals(1.05, bolt(21_000).finalMultiplier());
        ice().target(mob, field, 21_001).landed(21_001);
        assertEquals(1.08, bolt(21_001).finalMultiplier());
        FrostStacks.attack(owner, 2221006, Element.LIGHTING, true).target(mob, field, 21_002).landed(21_002);
        assertEquals(1.07, bolt(21_003).finalMultiplier());
    }

    private Monster targetWithSpeedTimer(MobStatusService timer) {
        var stats = new MonsterStats();
        stats.setHp(1_000);
        var boss = new Monster(100100, stats);
        boss.setBoss(true);
        boss.setMap(field);
        boss.setObjectId(800);
        boss.setPosition(new Point(10, 10));
        Channel channel;
        // Channel 静态初始化读取 ServiceProperty，隔离验证无需启动服务端容器。
        try (var manager = mockStatic(ServerManager.class)) {
            var context = mock(ApplicationContext.class);
            when(context.getBean(ServiceProperty.class)).thenReturn(new ServiceProperty());
            manager.when(ServerManager::getApplicationContext).thenReturn(context);
            channel = mock(Channel.class);
        }
        when(field.getMonsterByOid(800)).thenReturn(boss);
        when(field.getChannelServer()).thenReturn(channel);
        when(channel.getServiceAccess(ChannelServices.MOB_STATUS)).thenReturn(timer);
        return boss;
    }

    @Test void bossSlowRefreshOnlyCancelsOwnBitAndLateExpiryIsHarmless() {
        var timer = mock(MobStatusService.class);
        var boss = targetWithSpeedTimer(timer);
        ice().target(boss, field, 1).landed(1);
        var first = boss.getStati(MonsterStatus.SPEED);
        assertEquals(Map.of(MonsterStatus.SPEED, -15), first.getStati());
        assertEquals(2201004, first.getSkill().getId());
        var expired = ArgumentCaptor.forClass(Runnable.class);
        verify(timer).registerMobStatus(anyInt(), eq(first), expired.capture(), eq(20_000L));
        ice().target(boss, field, 2).landed(2);
        var next = boss.getStati(MonsterStatus.SPEED);
        assertEquals(Map.of(MonsterStatus.SPEED, -30), next.getStati());
        expired.getValue().run();
        assertSame(next, boss.getStati(MonsterStatus.SPEED));
        assertFalse(boss.replaceFrostSlow(first, null, 0, null));
        assertFalse(boss.replaceFrostSlow(next, new MonsterStatusEffect(
                Map.of(MonsterStatus.SPEED, -50), new Skill(2201003), null, false), 10_000, () -> {}));
        var thunder = FrostStacks.attack(owner, 2221006, Element.LIGHTING, true);
        thunder.target(boss, field, 3).landed(3);
        assertEquals(-15, boss.getStati(MonsterStatus.SPEED).getStati().get(MonsterStatus.SPEED));
        thunder.target(boss, field, 4).landed(4);
        assertNull(boss.getStati(MonsterStatus.SPEED));
    }

    @Test void expiredStrongSlowHandsOffOnlyTheRemainingTimeToTheOtherCaster() {
        var timer = mock(MobStatusService.class);
        var boss = targetWithSpeedTimer(timer);
        var clock = new AtomicLong(100);
        var peer = mock(Character.class);
        when(peer.getJob()).thenReturn(Job.IL_ARCHMAGE);
        when(peer.getMap()).thenReturn(field);
        when(peer.isAlive()).thenReturn(true);
        when(peer.getEditableSkills()).thenReturn(Map.of(beam, learned));
        ice().target(boss, field, clock.get()).landed(clock::get);
        ice().target(boss, field, clock.get()).landed(clock::get);
        var strong = boss.getStati(MonsterStatus.SPEED);
        var expireStrong = ArgumentCaptor.forClass(Runnable.class);
        verify(timer).registerMobStatus(anyInt(), eq(strong), expireStrong.capture(), eq(20_000L));
        clock.set(5_100);
        FrostStacks.attack(peer, 2201004, Element.ICE, true).target(boss, field, clock.get()).landed(clock::get);
        assertSame(strong, boss.getStati(MonsterStatus.SPEED));
        assertEquals(-30, strong.getStati().get(MonsterStatus.SPEED));
        // 强减速晚 150 毫秒到期，弱减速剩 4,850 毫秒，不能续成新的 20 秒。
        clock.set(20_250);
        expireStrong.getValue().run();
        var weak = boss.getStati(MonsterStatus.SPEED);
        assertEquals(-15, weak.getStati().get(MonsterStatus.SPEED));
        var expireWeak = ArgumentCaptor.forClass(Runnable.class);
        verify(timer).registerMobStatus(anyInt(), eq(weak), expireWeak.capture(), eq(4_850L));
        expireStrong.getValue().run();
        assertSame(weak, boss.getStati(MonsterStatus.SPEED));
        clock.set(25_100);
        expireWeak.getValue().run();
        assertNull(boss.getStati(MonsterStatus.SPEED));
    }

    @Test void anotherSpeedSourceSurvivesBothFrostExpiryAndRefreshedIce() {
        var timer = mock(MobStatusService.class);
        var boss = targetWithSpeedTimer(timer);
        var clock = new AtomicLong(10);
        ice().target(boss, field, clock.get()).landed(clock::get);
        var frost = boss.getStati(MonsterStatus.SPEED);
        var expired = ArgumentCaptor.forClass(Runnable.class);
        verify(timer).registerMobStatus(anyInt(), eq(frost), expired.capture(), eq(20_000L));
        var other = mock(MobSkill.class);
        when(other.getId()).thenReturn(new MobSkillId(MobSkillType.SLOW, 1));
        boss.applyMonsterBuff(Map.of(MonsterStatus.SPEED, -50), 0, 30_000, other, null);
        var foreign = boss.getStati(MonsterStatus.SPEED);
        clock.set(20_010);
        expired.getValue().run();
        assertSame(foreign, boss.getStati(MonsterStatus.SPEED));
        ice().target(boss, field, clock.get()).landed(clock::get);
        assertSame(foreign, boss.getStati(MonsterStatus.SPEED));
        verify(timer, never()).interruptMobStatus(anyInt(), eq(foreign));
    }

    private void pulse(VSkillHit hit, int id, int lines, int targets, Element element) {
        var impact = new VSkillImpact(id, 100, lines, targets, 0, 0, true, true, element, m -> true, m -> {});
        hit.applySpecial(impact, new Point(), () -> true);
    }

    @Test void snowSingleAndMultipleTargetsAndOnlyEveryFifthLandedShockConsumesOne() {
        OfflineHitFeedback.install(field);
        when(owner.calculateMaxBaseMagicDamage(anyInt())).thenReturn(1_000);
        when(owner.computeEffectiveDamageCap()).thenReturn(50_000L);
        when(field.getMonsters()).thenReturn(List.of(mob));
        List<Long> requests = new ArrayList<>();
        when(field.hitMonster(eq(owner), any(), anyLong())).thenAnswer(call -> {
            long damage = call.getArgument(2);
            requests.add(damage);
            return MonsterHit.applied(damage, false);
        });
        try (var events = mockStatic(VCoreEvents.class)) {
            var hit = new VSkillHit(owner, field, 30);
            var snow = mock(StatEffect.class);
            when(snow.getMobCount()).thenReturn(10);
            when(snow.getAttackCount()).thenReturn(12);
            when(snow.getDamage()).thenReturn(100);
            when(snow.getSourceId()).thenReturn(400021067);
            hit.apply(VSkillPattern.SNOW, snow, VSkillCast.ATTACK, new Point(), true, false, 0, () -> true);
            assertEquals(1.03, bolt(System.currentTimeMillis()).finalMultiplier());
            var other = enemy(78);
            when(field.getMonsters()).thenReturn(List.of(mob, other));
            hit.apply(VSkillPattern.SNOW, snow, VSkillCast.ATTACK, new Point(), true, false, 0, () -> true);
            assertEquals(1.04, bolt(System.currentTimeMillis()).finalMultiplier());
            assertEquals(1.01, FrostStacks.attack(owner, 2221006, Element.LIGHTING, true, false, false)
                    .target(other, field).finalMultiplier());
            when(field.getMonsters()).thenReturn(List.of(mob));
            pulse(hit, 400021002, 5, 15, Element.ICE);
            for (int i = 0; i < 4; i++) pulse(hit, 400021094, 8, 1, Element.LIGHTING);
            assertEquals(8 * 1050L, requests.getLast());
            pulse(hit, 400021094, 4, 2, Element.LIGHTING);
            when(mob.isBuffed(MonsterStatus.MAGIC_IMMUNITY)).thenReturn(true);
            pulse(hit, 400021094, 8, 1, Element.LIGHTING);
            when(mob.isBuffed(MonsterStatus.MAGIC_IMMUNITY)).thenReturn(false);
            assertEquals(1.05, bolt(System.currentTimeMillis()).finalMultiplier());
            pulse(hit, 400021094, 8, 1, Element.LIGHTING);
            assertEquals(1.04, bolt(System.currentTimeMillis()).finalMultiplier());
            pulse(hit, 400021030, 15, 12, Element.LIGHTING);
            assertEquals(15 * 1040L, requests.getLast());
            assertEquals(1.03, bolt(System.currentTimeMillis()).finalMultiplier());
        }
    }
}
