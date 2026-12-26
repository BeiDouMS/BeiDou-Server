package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.Packet;
import org.gms.server.StatEffect;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterStats;
import org.gms.server.maps.MapleMap;
import org.gms.service.VCoreEvents;
import org.gms.util.PacketCreator;
import org.gms.support.OfflineSkillContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;

import java.awt.Point;
import java.awt.Rectangle;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class VSkillMoveTest {
    @Test
    void spaceSlashRequiresAttackAndCannotSpendManaFromSpecialMove() {
        var hero = mock(Character.class);
        var client = mock(Client.class);
        when(hero.getJob()).thenReturn(Job.HERO);
        when(hero.getSkillLevel(400011027)).thenReturn(1);
        var skill = new Skill(400011027);
        var effect = mock(StatEffect.class);
        skill.addLevelEffect(effect);
        SpecialMoveHandler.castFifthMove(mock(InPacket.class), client, hero, skill, 12345L);
        verifyNoInteractions(effect);
        verify(hero, never()).addCooldown(anyInt(), anyLong(), anyLong());
    }

    @Test
    void spaceSlashIntersectsEdgeButRejectsOutliersEvenWithMonsterBounds() {
        var hero = mock(Character.class);
        when(hero.getPosition()).thenReturn(new Point(-123, 455));
        var mob = mock(Monster.class);
        var stats = mock(MonsterStats.class);
        when(mob.getStats()).thenReturn(stats);
        when(stats.hasBbox()).thenReturn(true);
        when(stats.getBboxMinX()).thenReturn(-20);
        when(stats.getBboxMaxX()).thenReturn(20);
        when(stats.getBboxMinY()).thenReturn(-37);
        when(mob.getPosition()).thenReturn(new Point(580, 303));
        var skill = mock(StatEffect.class);
        when(skill.hasBoundingBox()).thenReturn(true);
        when(skill.calculateBoundingBox(any(Point.class), eq(false))).thenAnswer(call -> {
            Point p = call.getArgument(0);
            return new Rectangle(p.x - 520, p.y - 350, 1210, 540);
        });
        var attack = new AbstractDealDamageHandler.AttackInfo();
        attack.direction = 1;
        attack.skill = 400011027;
        assertTrue(AbstractDealDamageHandler.isWithinAttackBox(hero, mob, skill, attack, null, null));
        when(mob.getPosition()).thenReturn(new Point(610, 303));
        assertFalse(AbstractDealDamageHandler.isWithinAttackBox(hero, mob, skill, attack, null, null));
        assertTrue(AbstractDealDamageHandler.isWithinAttackBox(hero, mob, skill, attack, null, new Point(-90, 455)));
        when(skill.hasBoundingBox()).thenReturn(false);
        assertFalse(AbstractDealDamageHandler.isWithinAttackBox(hero, mob, skill, attack, new Point(-90, 455), null));
    }

    @Test
    void successfulBuffIsBroadcastExactlyOnceAtTheServerLevelAfterPayment() {
        Client client = mock(Client.class);
        Character hero = mock(Character.class);
        MapleMap map = mock(MapleMap.class);
        when(client.getPlayer()).thenReturn(hero);
        when(hero.getMap()).thenReturn(map);
        when(hero.getJob()).thenReturn(Job.HERO);
        when(hero.getId()).thenReturn(123);
        when(hero.getLevel()).thenReturn(200);
        when(hero.isFacingLeft()).thenReturn(true);
        Skill skill = new Skill(400001010);
        when(hero.getSkillLevel(skill.getId())).thenReturn(1);
        StatEffect effect = mock(StatEffect.class);
        when(effect.getCooldown()).thenReturn(3);
        when(effect.canPayVSkillCost(hero)).thenReturn(false, true, true);
        when(effect.applyTo(hero, null)).thenReturn(false, true);
        skill.addLevelEffect(effect);
        try (var special = mockStatic(VCoreEvents.class)) {
            for (int i = 0; i < 3; i++) {
                InPacket packet = mock(InPacket.class);
                SpecialMoveHandler.castFifthMove(packet, client, hero, skill, 567L);
                if (i < 2) {
                    verifyNoInteractions(map);
                    special.verifyNoInteractions();
                    verify(hero, never()).addCooldown(anyInt(), anyLong(), anyLong());
                }
            }
            special.verify(() -> VCoreEvents.skill(hero));
            verify(hero).addCooldown(skill.getId(), 567L, 3000L);
            verify(hero, never()).setDojoEnergy(anyInt());
            var broadcast = ArgumentCaptor.forClass(Packet.class);
            verify(map).broadcastMessage(eq(hero), broadcast.capture(), eq(false));
            assertArrayEquals(PacketCreator.showEffect_SkillUse(123, skill.getId(), 200, 1, (byte) 1).getBytes(),
                    broadcast.getValue().getBytes());
        }
    }
}
