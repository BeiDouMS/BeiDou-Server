package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.inventory.HexaSkill;
import org.gms.model.pojo.SkillEntry;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.Packet;
import org.gms.server.StatEffect;
import org.gms.service.HexaMatrixService;
import org.gms.service.VCoreEvents;
import org.gms.support.HexaMeleeFixture;
import org.gms.support.OfflineSkillContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.awt.Point;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class HexaMeleeTest extends HexaMeleeFixture {
    private final Character hero = mock(Character.class);
    private final Client client = mock(Client.class);
    private final StatEffect effect = mock(StatEffect.class);
    private final Skill skill = new Skill(HERO);
    private final HexaSkill learned = new HexaSkill(HERO, 30);

    @BeforeEach
    void prepare() throws ClassNotFoundException {
        when(hero.getId()).thenReturn(17);
        when(hero.getSkillLevel(HERO)).thenReturn(30);
        var lower = mock(StatEffect.class);
        for (int level = 1; level < 30; level++) skill.addLevelEffect(lower);
        skill.addLevelEffect(effect);
        prepareCombat(client, hero, effect);
    }

    private int attack(int count) {
        try (var factory = mockStatic(SkillFactory.class);
             var service = mockStatic(HexaMatrixService.class)) {
            factory.when(() -> SkillFactory.getSkill(HERO)).thenReturn(skill);
            service.when(() -> HexaMatrixService.getSkills(17)).thenReturn(List.of(learned));
            return attack(client, count);
        }
    }

    @Test void invalidHitCountsStopBeforeReadingTargetsOrCharging() {
        assertEquals(6, attack(0x22));
        assertEquals(6, attack(0x13));
        verify(effect, never()).applyTo(hero);
        verifyRejected();
    }

    @Test void twoLinesAndSecondPressDuringCooldownPayBroadcastAndHitOnlyOnce() {
        attack(0x12);
        verify(map).hitMonster(hero, target, 60L);
        verify(effect).applyTo(hero);
        attack(0x12);
        verify(effect).applyTo(hero);
        verify(hero).addCooldown(eq(HERO), anyLong(), eq(360_000L));
        verify(map).broadcastMessage(eq(hero), any(Packet.class), eq(false), eq(true));
        verify(map).hitMonster(any(), any(), anyLong());
    }

    @Test void revokedRankBetweenParseAndBroadcastNeverChargesTheNewRank() {
        when(hero.getSkillLevel(HERO)).thenReturn(30, 1);
        attack(0x12);
        verify(effect, never()).applyTo(hero);
        verify(skill.getEffect(1), never()).applyTo(hero);
        verifyRejected();
    }

    @Test void insufficientResourcesDoNotConsumeTheCooldown() {
        when(effect.canPayVSkillCost(hero)).thenReturn(false);
        attack(0x12);
        verify(effect, never()).applyTo(hero);
        verifyRejected();
    }

    @Test void paymentLostBetweenCheckAndApplicationDoesNotDealDamage() {
        when(effect.applyTo(hero)).thenReturn(false);
        attack(0x12);
        verify(effect).applyTo(hero);
        verifyRejected();
    }

    @Test void matrixOnlyDisabledOrInactiveRowsCannotAttack() {
        learned.setDisabled(true);
        attack(0x12);
        learned.setDisabled(false);
        learned.setEnabled(false);
        attack(0x12);
        verify(effect, never()).applyTo(hero);
        verifyRejected();
    }

    @Test void specialMoveOnlyAppliesTheEffectiveGrantAndPaysBeforeCooldown() {
        int id = 1141502;
        Skill shortTemplate = new Skill(id);
        shortTemplate.addLevelEffect(effect);
        var packet = mock(InPacket.class);
        when(hero.getSkillLevel(id)).thenReturn(30);
        when(hero.getEditableSkills()).thenReturn(Map.of(shortTemplate, new SkillEntry((byte) 30, 30, -1)));
        when(hero.getSkillExpiration(shortTemplate)).thenReturn(1L, -1L);
        when(effect.applyTo(hero, (Point) null)).thenReturn(false, true);
        try (var events = mockStatic(VCoreEvents.class)) {
            SpecialMoveHandler.castFifthMove(packet, client, hero, shortTemplate, 1L);
            verify(effect, never()).applyTo(hero, (Point) null);
            SpecialMoveHandler.castFifthMove(packet, client, hero, shortTemplate, 2L);
            verify(hero, never()).addCooldown(anyInt(), anyLong(), anyLong());
            events.verifyNoInteractions();
            SpecialMoveHandler.castFifthMove(packet, client, hero, shortTemplate, 3L);
            verify(effect, times(2)).applyTo(hero, (Point) null);
            verify(hero).addCooldown(id, 3L, 360_000L);
            events.verify(() -> VCoreEvents.skill(hero));
        }
    }

    private void verifyRejected() {
        verify(hero, never()).addCooldown(anyInt(), anyLong(), anyLong());
        verify(map, never()).broadcastMessage(eq(hero), any(Packet.class), eq(false), eq(true));
        verify(map, never()).hitMonster(any(), any(), anyLong());
    }
}
