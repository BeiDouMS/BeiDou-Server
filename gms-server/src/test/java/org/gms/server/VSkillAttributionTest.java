package org.gms.server;

import org.gms.client.Character;
import org.gms.client.status.MonsterStatus;
import org.gms.combat.element.ElementalConfig;
import org.gms.combat.element.ElementalEnchantService;
import org.gms.combat.element.ElementalSnapshot;
import org.gms.server.life.Element;
import org.gms.server.life.ElementalEffectiveness;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterHit;
import org.gms.server.life.MonsterStats;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineHitFeedback;
import org.gms.service.VCoreEvents;
import org.gms.support.OfflineSkillContext;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.awt.Point;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class VSkillAttributionTest {
    private final Character player = mock(Character.class);
    private final MapleMap field = mock(MapleMap.class);
    private final Monster target = mock(Monster.class);
    private final AtomicInteger callbacks = new AtomicInteger();
    private final VSkillImpact impact = new VSkillImpact(400031006, 100, 2, 1, 0, 0,
            true, false, Element.NEUTRAL, m -> m == target, m -> callbacks.incrementAndGet());
    private final VSkillHit pulse = new VSkillHit(player, field, 1);

    @BeforeEach void setup() {
        OfflineHitFeedback.install(field);
        when(player.getMap()).thenReturn(field);
        when(player.isAlive()).thenReturn(true);
        when(player.calculateMaxBaseDamage(anyInt())).thenReturn(100);
        when(player.computeEffectiveDamageCap()).thenReturn(2000L);
        when(target.getObjectId()).thenReturn(8);
        when(target.getStats()).thenReturn(mock(MonsterStats.class));
        when(target.isAlive()).thenReturn(true);
        when(target.getPosition()).thenReturn(new Point(2, 3));
        when(target.getElementalEffectiveness(any())).thenReturn(ElementalEffectiveness.NORMAL);
        when(field.getMonsterByOid(8)).thenReturn(target);
        when(field.getMonsters()).thenReturn(List.of(target));
    }

    @Test void teammateFinishingDuringOurCallbackDoesNotConferTheirKillingBlow() {
        when(field.hitMonster(player, target, 200L)).thenAnswer(call -> {
            when(target.isAlive()).thenReturn(false);
            return MonsterHit.applied(200, false);
        });
        try (var events = mockStatic(VCoreEvents.class);
             var packets = mockStatic(PacketCreator.class);
             var service = mockStatic(ElementalEnchantService.class)) {
            assertEquals(1, pulse.applySpecial(impact, new Point(), () -> true).size());
            assertEquals(1, callbacks.get());
            assertEquals(0, pulse.killedNormal());
            verify(player).dptOnDamage(impact.id(), 200);
            events.verify(() -> VCoreEvents.attack(player, Map.of(8, 2)));
        }
    }

    @Test void lostRaceDoesNotTriggerAHitOrCore() {
        when(field.hitMonster(player, target, 200L)).thenReturn(MonsterHit.NONE);
        try (var events = mockStatic(VCoreEvents.class);
             var packets = mockStatic(PacketCreator.class);
             var service = mockStatic(ElementalEnchantService.class)) {
            assertTrue(pulse.applySpecial(impact, new Point(), () -> true).isEmpty());
            assertEquals(0, callbacks.get());
            assertEquals(0, pulse.killedNormal());
            packets.verify(() -> PacketCreator.skillHit(anyInt(), anyLong(), anyInt(), anyInt(), anyByte(), anyByte()), never());
            verify(player, never()).dptOnDamage(anyInt(), anyLong());
            events.verifyNoInteractions();
        }
    }

    @Test void bonusFinisherOnlyCountsTheRemainingHpOnce() {
        var defaults = ElementalConfig.defaults();
        var service = mock(ElementalEnchantService.class);
        when(service.getSnapshot(player)).thenReturn(ElementalSnapshot.builder().activeElem((byte) 1).build());
        when(field.hitMonster(player, target, 200L)).thenReturn(MonsterHit.applied(200, false));
        when(field.hitMonster(player, target, 30L)).thenReturn(MonsterHit.applied(4, true));
        try (var events = mockStatic(VCoreEvents.class);
             var packets = mockStatic(PacketCreator.class);
             var config = mockStatic(ElementalConfig.class);
             var provider = mockStatic(ElementalEnchantService.class)) {
            config.when(ElementalConfig::load).thenReturn(defaults);
            provider.when(ElementalEnchantService::getInstance).thenReturn(service);
            assertEquals(1, pulse.applySpecial(impact, new Point(), () -> true).size());
            assertEquals(1, callbacks.get());
            assertEquals(1, pulse.killedNormal());
            verify(player).dptOnDamage(impact.id(), 204);
            packets.verify(() -> PacketCreator.elementBonusDamage(eq(0), eq(8), eq((byte) 1),
                    anyByte(), eq(4L), anyByte(), eq(0), eq(true)));
            events.verify(() -> VCoreEvents.attack(player, Map.of(8, 2)));
            verify(field, times(2)).hitMonster(eq(player), eq(target), anyLong());
        }
    }

    @Test void directKillingBlowSkipsBonusAndAcceptsTrueSnipingImmunityException() {
        when(target.isBuffed(MonsterStatus.WEAPON_IMMUNITY)).thenReturn(true);
        when(field.hitMonster(player, target, 200L)).thenReturn(MonsterHit.applied(11, true));
        try (var events = mockStatic(VCoreEvents.class);
             var packets = mockStatic(PacketCreator.class);
             var service = mockStatic(ElementalEnchantService.class)) {
            assertEquals(1, pulse.applySpecial(impact, new Point(), () -> true).size());
            assertEquals(1, callbacks.get());
            assertEquals(1, pulse.killedNormal());
            verify(player).dptOnDamage(impact.id(), 11);
            verify(field).hitMonster(eq(player), eq(target), anyLong());
        }
    }
}
