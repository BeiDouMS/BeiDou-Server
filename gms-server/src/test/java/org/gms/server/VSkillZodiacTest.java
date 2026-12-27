package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.net.packet.Packet;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterHit;
import org.gms.server.life.MonsterStats;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineHitFeedback;
import org.gms.service.VCoreEvents;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.gms.support.OfflineSkillContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
class VSkillZodiacTest {
    private record Callback(long at, Runnable action) {}
    private final PriorityQueue<Callback> queue = new PriorityQueue<>(Comparator.comparingLong(Callback::at));
    private final Character owner = mock(Character.class);
    private final MapleMap field = mock(MapleMap.class);
    private final Item weapon = mock(Item.class);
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
        when(owner.getId()).thenReturn(18671);
        when(owner.getMap()).thenReturn(field);
        when(owner.isLoggedInWorld()).thenReturn(true);
        when(owner.isAlive()).thenReturn(true);
        when(owner.isFacingLeft()).thenReturn(true);
        when(owner.getPosition()).thenReturn(new Point(13, 21));
        when(owner.calculateMaxBaseDamage(anyInt())).thenReturn(1000);
        when(owner.calculateMaxBaseMagicDamage(anyInt())).thenReturn(1000);
        when(owner.computeEffectiveDamageCap()).thenReturn(20000L);
        when(field.getCharacterById(18671)).thenReturn(owner);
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

    private void equip(int id, int duration, int cd) {
        when(owner.getSkillLevel(id)).thenReturn(30);
        register(id, duration, cd);
    }

    private void use(int id) {
        VSkillCast.use(owner, id, 12345 + time.get(), time::get);
    }

    private long phases(int phase) {
        return packets.stream().filter(b -> b.length >= 23 && b[11] == phase
                && ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).getInt(6) == ZODIAC.id).count();
    }

    private void start() {
        start(Job.EVAN10, 1380000);
    }

    private void start(Job job, int item) {
        when(owner.getJob()).thenReturn(job);
        when(weapon.getItemId()).thenReturn(item);
        when(owner.getMp()).thenReturn(10000);
        equip(ZODIAC.id, 10000, 120);
        equip(ELEMENTAL.id, -1000, 60);
        for (int child = 400021013; child <= 400021015; child++) register(child, 0, 0);
        equip(400021046, -1000, 15);
        var dragon = effects.get(400021046);
        when(dragon.getDamage()).thenReturn(1909);
        when(dragon.getAttackCount()).thenReturn(8);
        when(dragon.getMobCount()).thenReturn(12);
        register(22001010, 0, 0);
        use(ZODIAC.id);
        assertEquals(1, phases(VSkillCast.START));
    }

    private void plain(int n) {
        for (int i = 0; i < n; i++) VSkillCast.ownerAttacked(owner, 22001010, Map.of(789, 3, 790, 2));
    }

    @Test
    void nativeElementListOverridesLegacyTemplateAndRejectsNonEvanOrSyntheticHits() {
        start();
        register(22111011, 0, 0);
        register(22141011, 0, 0);
        register(1121008, 0, 0);
        for (int i = 0; i < 26; i++) {
            for (int id : new int[]{22111011, 22141011, 1121008, 22171095, 400021073, 400021095,
                    400021012, 400021013, 400021046, 400020046, 400020051}) {
                VSkillCast.ownerAttacked(owner, id, Map.of(789, 7));
            }
            VSkillCast.ownerAttacked(owner, 22001010, Map.of());
            VSkillCast.ownerAttacked(owner, 22001010, Map.of(789, 0));
        }
        plain(18);
        assertEquals(0, phases(VSkillCast.EXTEND));
        plain(2);
        assertEquals(1, phases(VSkillCast.EXTEND));
        advance(1799);
        assertEquals(0, phases(VSkillCast.ATTACK));
        advance(1800);
        assertEquals(1, phases(VSkillCast.ATTACK));
        verify(effects.get(ZODIAC.id)).applyTo(owner);
    }

    @Test
    void elementalOnlyItsFirstWaveIsElementalAndAnEmptyFirstWaveDoesNotRollOver() {
        start();
        plain(22);
        when(mob.getPosition()).thenReturn(new Point(999, 99));
        use(ELEMENTAL.id);
        advance(500);
        when(mob.getPosition()).thenReturn(new Point(-90, 21));
        advance(2069);
        assertEquals(0, phases(VSkillCast.EXTEND));
        advance(2070);
        assertEquals(1, phases(VSkillCast.EXTEND));
    }

    @Test
    void realDragonFusionAndRecallWavesOnlyChargeOncePerElementAndNeverRepay() {
        start();
        plain(7);
        use(400021046);
        advance(1600); // BREAK ×5
        use(ELEMENTAL.id);
        advance(3000); // ELEMENTAL 3+1+1, BREATH 3 (3 hits)
        use(400021046);
        advance(5950); // ELEMENTAL +1, RECALL 3 (6 hits) = 24
        verify(owner, times(5)).dptOnDamage(eq(400021046), anyLong());
        verify(owner, times(3)).dptOnDamage(eq(400020046), anyLong());
        verify(owner, times(6)).dptOnDamage(eq(400020051), anyLong());
        assertEquals(0, phases(VSkillCast.EXTEND));
        plain(1);
        assertEquals(1, phases(VSkillCast.EXTEND));
        verify(effects.get(400021046)).applyTo(owner);
        verify(effects.get(ELEMENTAL.id)).applyTo(owner);
    }

    @Test
    void ninthJobWithWandCanCompleteTheSequenceWithoutNeutralFiller() {
        start(Job.EVAN9, 1372000);
        use(400021046);
        advance(1600);
        use(ELEMENTAL.id);
        advance(3000);
        use(400021046);
        advance(5950);
        for (int skill : new int[]{22111011, 22141011, 22171062}) {
            register(skill, 0, 0);
            assertEquals(0, phases(VSkillCast.EXTEND));
            VSkillCast.ownerAttacked(owner, skill, Map.of(789, 1));
        }
        assertEquals(1, phases(VSkillCast.EXTEND));
        advance(7750);
        verify(owner).dptOnDamage(eq(ZODIAC.id), anyLong());
    }

    @Test
    void missesExpiryAndLeaveCannotUnlockOrLeakIntoAReplacementCast() {
        start();
        plain(24);
        when(mob.getPosition()).thenReturn(new Point(999, 99));
        use(400021046);
        advance(2501);
        assertEquals(0, phases(VSkillCast.EXTEND));
        time.set(12000);
        plain(2);
        assertEquals(0, phases(VSkillCast.EXTEND));
        VSkillCast.leave(owner);
        use(ZODIAC.id);
        assertEquals(2, phases(VSkillCast.START));
        plain(1);
        advance(12500);
        assertEquals(0, phases(VSkillCast.EXTEND));
    }
}
