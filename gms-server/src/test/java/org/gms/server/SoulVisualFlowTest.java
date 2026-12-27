package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Job;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.net.packet.Packet;
import org.gms.server.life.Element;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterHit;
import org.gms.client.status.MonsterStatus;
import org.gms.util.PacketCreator;
import java.util.function.LongConsumer;
import org.gms.server.life.MonsterStats;
import org.gms.server.maps.MapleMap;
import org.gms.util.I18nUtil;
import org.junit.jupiter.api.Test;

import java.awt.Point;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Timer, inventory ownership and map are isolated. The production caster builds real wire packets. */
class SoulVisualFlowTest {
    @Test void summonHitsInRangeAndDismissesAfterSwap() { replay(2591007); }
    @Test void mugongGrantsPercentUntilExpiry() { replay(2591008); }
    @Test void directAttackChecksDistanceAndCannotSpendAgain() { replay(2591000); }

    @Test void lotusAndEnragedLotusSummonAndDismiss() { replay(2591419); replay(2591427); replay(2591460); }

    @Test void delayedPulseCannotDismissANewSummonOfTheSameSkill() { replay(2591007, true); }

    private void replay(int id) { replay(id, false); }

    @Test void departureAfterPaymentKeepsTheCooldownAndRecalculatesWithoutFieldEffects() {
        replay(2591000, false, true);
        replay(2591007, false, true);
        replay(2591008, false, true);
    }

    private void replay(int id, boolean replace) { replay(id, replace, false); }

    private enum Outcome { NORMAL, OVERKILL, BLOCKED, IMMUNE, SEALED, WARP, DOT, STATUS, RESIST, BOSS }

    @Test void importedStatusesRequireACommittedEffectAndKeepTheAimSnapshot() {
        replay(2591218, false, false, Outcome.STATUS);
        replay(2591218, false, false, Outcome.RESIST);
        replay(2591218, false, false, Outcome.BOSS);
        replay(2591202, false, false, Outcome.STATUS);
        replay(2591288, false, false, Outcome.STATUS);
        replay(2591288, false, false, Outcome.RESIST);
    }

    @Test void feedbackUsesActualDamageAndBlocksInvalidFollowUps() {
        replay(2591000, false, false, Outcome.OVERKILL);
        for (Outcome result : List.of(Outcome.BLOCKED, Outcome.IMMUNE, Outcome.SEALED, Outcome.WARP, Outcome.DOT))
            replay(2591006, false, false, result);
    }

    private void replay(int id, boolean replace, boolean depart) {
        replay(id, replace, depart, Outcome.NORMAL);
    }

    private void replay(int id, boolean replace, boolean depart, Outcome outcome) {
        var chr = mock(Character.class);
        var map = mock(MapleMap.class);
        var inv = mock(Inventory.class);
        var equip = new Equip(1302248,(short)-11);
        equip.setExpiration(-1L);
        equip.setSoulEnchanter(2590004);
        assertTrue(SoulRules.attach(equip,id,new Random(282)));
        var rule = SoulActive.equipped(equip,0);
        when(chr.getId()).thenReturn(77);
        when(chr.getClient()).thenReturn(mock(Client.class));
        when(chr.isAlive()).thenReturn(true);
        when(chr.getInventory(InventoryType.EQUIPPED)).thenReturn(inv);
        when(inv.getItem((short)-11)).thenReturn(equip);
        when(chr.getMap()).thenReturn(map);
        when(map.getCharacterById(77)).thenReturn(chr);
        when(chr.payForSoul(map,equip,rule,0L)).thenReturn(SoulActive.Payment.OK,SoulActive.Payment.COOLING);
        when(chr.getPosition()).thenReturn(new Point(1,1));
        when(chr.isFacingLeft()).thenReturn(true);
        when(chr.getJobStyle()).thenReturn(Job.WARRIOR);
        when(chr.calculateMaxBaseDamage(anyInt())).thenReturn(100);
        var mob = mock(Monster.class);
        var far = mock(Monster.class);
        when(mob.isAlive()).thenReturn(true);
        when(mob.getStats()).thenReturn(mock(MonsterStats.class));
        when(mob.getPosition()).thenReturn(new Point(-100,-7));
        when(mob.getObjectId()).thenReturn(49);
        when(map.getMonsterByOid(49)).thenReturn(mob);
        when(mob.isSealedForDamage()).thenReturn(outcome == Outcome.SEALED);
        when(mob.isBuffed(MonsterStatus.WEAPON_IMMUNITY)).thenReturn(outcome == Outcome.IMMUNE);
        when(mob.isBoss()).thenReturn(outcome == Outcome.BOSS);
        when(mob.applyStatus(eq(chr), any(), eq(false), anyLong())).thenReturn(outcome == Outcome.STATUS);
        if (outcome == Outcome.STATUS) {
            when(chr.getPosition()).thenReturn(new Point(1,1), new Point(100,100));
            when(chr.isFacingLeft()).thenReturn(true, false);
        }
        when(map.hitMonsterWithFeedback(eq(chr), eq(mob), anyLong(), any())).thenAnswer(call -> {
            if (outcome == Outcome.BLOCKED) return MonsterHit.BLOCKED;
            long damage = outcome == Outcome.OVERKILL ? 17L : call.<Long>getArgument(2);
            call.<LongConsumer>getArgument(3).accept(damage);
            if (outcome == Outcome.WARP) when(chr.isChangingMaps()).thenReturn(true);
            return MonsterHit.applied(damage, outcome == Outcome.OVERKILL);
        });
        when(far.isAlive()).thenReturn(true);
        when(far.getStats()).thenReturn(mock(MonsterStats.class));
        when(far.getPosition()).thenReturn(new Point(12000,-7));
        when(map.getAllMonsters()).thenReturn(List.of(mob,far));
        var timer=mock(TimerManager.class);
        var tasks=new ArrayDeque<Runnable>();
        doAnswer(call -> { tasks.add(call.getArgument(0)); return null; })
                .when(timer).schedule(any(Runnable.class),anyLong());
        var phases=new ArrayList<Integer>();
        var damagePackets = new ArrayList<byte[]>();
        doAnswer(call -> {
            Packet p=call.getArgument(0);
            var wire=ByteBuffer.wrap(p.getBytes()).order(ByteOrder.LITTLE_ENDIAN);
            if (Short.toUnsignedInt(wire.getShort())!=0x375B) damagePackets.add(p.getBytes());
            else {
                assertEquals(77,wire.getInt());
                assertEquals(rule.id(),wire.getInt());
                phases.add(Byte.toUnsignedInt(wire.get()));
                assertEquals(1,wire.get());
                assertEquals(1,wire.getShort());
                assertEquals(1,wire.getShort());
                assertEquals(rule.seconds(),wire.getShort());
                int count=Byte.toUnsignedInt(wire.get());
                assertEquals(count*4,wire.remaining());
                if (outcome == Outcome.STATUS) assertEquals(1, count);
                if (outcome == Outcome.RESIST) assertEquals(rule.damage() > 0 ? 1 : 0, count);
                if (outcome == Outcome.BOSS) assertEquals(0, count);
                if (count>0) {
                    assertEquals(1,count);
                    assertEquals(-100,wire.getShort());
                    assertEquals(-7,wire.getShort());
                }
            }
            return null;
        }).when(map).broadcastMessage(any(Packet.class));
        try (var clock=mockStatic(TimerManager.class);
             var items=mockStatic(ItemInformationProvider.class);
             var messages=mockStatic(I18nUtil.class)) {
            clock.when(TimerManager::getInstance).thenReturn(timer);
            var templates = mock(ItemInformationProvider.class);
            items.when(ItemInformationProvider::getInstance).thenReturn(templates);
            when(templates.getEquipStats(equip.getItemId())).thenReturn(Map.of("reqLevel", 100));
            var activations = new ArrayList<Character>();
            var service = new SoulActive(activations::add);
            if (depart) {
                doAnswer(call -> {
                    service.clear(chr);
                    return SoulActive.Payment.OK;
                }).when(chr).payForSoul(map,equip,rule,0L);
                service.use(chr);
                assertFalse(service.current(0L));
                assertTrue(activations.isEmpty());
                verify(chr).sendPacket(argThat(packet -> java.util.Arrays.equals(packet.getBytes(),
                        PacketCreator.skillCooldown(rule.id(),rule.cooldown()).getBytes())));
                verify(chr).reapplyLocalStats();
                verify(map, never()).hitMonsterWithFeedback(eq(chr), any(), anyLong(), any());
                assertTrue(phases.isEmpty());
                assertTrue(tasks.isEmpty());
                assertEquals(0, service.attackPercent());
                return;
            }
            service.use(chr);
            assertEquals(List.of(chr), activations);
            if (outcome == Outcome.STATUS || outcome == Outcome.RESIST || outcome == Outcome.BOSS) {
                assertEquals(List.of(0), phases);
                assertEquals(rule.damage() > 0 ? 1 : 0, damagePackets.size());
                if (outcome == Outcome.BOSS) {
                    verify(mob, never()).applyStatus(any(), any(), anyBoolean(), anyLong());
                } else {
                    var expected = rule.id() == 80001321
                            ? Map.of(MonsterStatus.SPEED, -80) : Map.of(MonsterStatus.STUN, 1);
                    verify(mob).applyStatus(eq(chr), argThat(status ->
                            status.getSkill().getId() == rule.id()
                            && status.getSkill().getElement() == Element.NEUTRAL
                            && status.getStati().equals(expected)), eq(false), eq(rule.seconds() * 1000L));
                }
                return;
            }
            if (outcome != Outcome.NORMAL) {
                if (outcome == Outcome.OVERKILL) {
                    assertEquals(1, damagePackets.size());
                    assertArrayEquals(PacketCreator.damageMonster(49,17,0).getBytes(), damagePackets.get(0));
                } else if (outcome == Outcome.WARP) {
                    assertTrue(phases.isEmpty());
                    assertEquals(1, damagePackets.size());
                } else if (outcome == Outcome.DOT) {
                    for (int i = 0; i < rule.ticksFor() / rule.interval(); i++) tasks.remove().run();
                    assertEquals(11, damagePackets.size());
                    assertArrayEquals(PacketCreator.damageMonster(49,500,0).getBytes(), damagePackets.get(10));
                } else {
                    assertTrue(damagePackets.isEmpty());
                    if (outcome != Outcome.BLOCKED)
                        verify(map,never()).hitMonsterWithFeedback(any(), any(), anyLong(), any());
                }
                assertTrue(tasks.isEmpty());
                return;
            }
            if (replace) {
                service.unequipped(chr);
                when(chr.payForSoul(map,equip,rule,1L)).thenReturn(SoulActive.Payment.OK);
                service.use(chr);
                tasks.remove().run();
                assertEquals(List.of(1,1), phases);
                verify(map, never()).hitMonsterWithFeedback(eq(chr), any(), anyLong(), any());
                tasks.remove().run();
                assertEquals(List.of(1,1,2), phases);
                service.clear(chr);
                tasks.remove().run();
                assertEquals(List.of(1,1,2,3), phases);
                assertTrue(tasks.isEmpty());
                return;
            }
            service.use(chr);
            if (rule.summon()) {
                assertEquals(List.of(1),phases);
                tasks.remove().run();
                verify(map).hitMonsterWithFeedback(eq(chr),eq(mob),eq((long)rule.damage()),any());
                when(inv.getItem((short)-11)).thenReturn(null);
                tasks.remove().run();
                assertEquals(List.of(1,2,3),phases);
            } else {
                assertEquals(List.of(0),phases);
                if (id==2591008) {
                    assertEquals(25,service.attackPercent());
                    tasks.remove().run();
                    assertEquals(0,service.attackPercent());
                } else {
                    verify(map).hitMonsterWithFeedback(eq(chr),eq(mob),eq(2500L),any());
                }
            }
            verify(map,never()).hitMonsterWithFeedback(eq(chr),eq(far),anyLong(),any());
            assertTrue(tasks.isEmpty());
        }
    }
}
