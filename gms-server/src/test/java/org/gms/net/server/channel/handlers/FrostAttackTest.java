package org.gms.net.server.channel.handlers;

import org.gms.client.BuffStat;
import org.gms.client.CannoneerSlumber;
import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.status.MonsterStatus;
import org.gms.combat.element.ElementalEnchantService;
import org.gms.combat.stat.CombatStatProfile;
import org.gms.model.pojo.SkillEntry;
import org.gms.net.server.channel.handlers.AbstractDealDamageHandler.AttackInfo;
import org.gms.server.StatEffect;
import org.gms.server.VSkillCast;
import org.gms.server.life.Element;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterHit;
import org.gms.server.life.MonsterStats;
import org.gms.server.maps.MapleMap;
import org.gms.server.weather.WeatherElementDamage;
import org.gms.server.weather.WeatherMapVisibility;
import org.gms.service.VCoreEvents;
import org.gms.support.OfflineGameContext;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.MockedStatic;

import java.awt.Point;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class FrostAttackTest {
    private final Character owner = mock(Character.class);
    private final MapleMap field = mock(MapleMap.class);
    private final Monster mob = mock(Monster.class);
    private final List<Long> requests = new ArrayList<>();

    private void cast(MockedStatic<SkillFactory> factory, int id, Element element, Long... lines) {
        var skill = mock(Skill.class);
        when(skill.getId()).thenReturn(id);
        when(skill.getElement()).thenReturn(element);
        factory.when(() -> SkillFactory.getSkill(id)).thenReturn(skill);
        var effect = mock(StatEffect.class);
        when(effect.getFixDamage()).thenReturn(-1);
        when(effect.getMobCount(owner)).thenReturn(1);
        when(effect.applyTo(owner)).thenReturn(true);
        var info = spy(new AttackInfo());
        info.skill = id;
        info.magic = true;
        info.numAttacked = 1;
        info.numDamage = lines.length;
        info.allDamage = new HashMap<>(Map.of(9, List.of(lines)));
        doReturn(effect).when(info).getAttackEffect(owner, skill);
        mock(AbstractDealDamageHandler.class, CALLS_REAL_METHODS).applyAttack(info, owner, 1);
    }

    @Test void ordinaryIceAndThunderCountOncePerTargetAfterSettlement() {
        when(owner.isAlive()).thenReturn(true);
        when(owner.cannonSlumber()).thenReturn(new CannoneerSlumber());
        when(owner.getBuffedValue(any(BuffStat.class))).thenReturn(null);
        when(owner.getId()).thenReturn(7);
        when(owner.getJob()).thenReturn(Job.IL_ARCHMAGE);
        when(owner.getPosition()).thenReturn(new Point(90, 120));
        when(owner.getMap()).thenReturn(field);
        when(owner.getCombatStatProfile()).thenReturn(CombatStatProfile.EMPTY);
        when(owner.computeEffectiveDamageCap()).thenReturn(10_000L);
        when(owner.getEditableSkills()).thenReturn(Map.of(new Skill(2201004), new SkillEntry((byte) 1, 30, -1)));
        when(field.getCharacterById(7)).thenReturn(owner);
        when(field.getMonsterByOid(9)).thenReturn(mob);
        when(mob.getObjectId()).thenReturn(9);
        when(mob.getStats()).thenReturn(mock(MonsterStats.class));
        when(mob.getStats().hasBbox()).thenReturn(true);
        when(mob.getPosition()).thenReturn(new Point(95, 120));
        when(mob.getHp()).thenReturn(100_000L);
        when(mob.isAlive()).thenReturn(true);
        when(field.hitMonster(eq(owner), eq(mob), anyLong())).thenAnswer(call -> {
            long amount = call.getArgument(2);
            requests.add(amount);
            return amount == 777 ? MonsterHit.BLOCKED : MonsterHit.applied(amount, false);
        });
        try (var packets = mockStatic(PacketCreator.class);
             var casts = mockStatic(VSkillCast.class);
             var events = mockStatic(VCoreEvents.class);
             var elements = mockStatic(ElementalEnchantService.class);
             var sky = mockStatic(WeatherMapVisibility.class);
             var weather = mockStatic(WeatherElementDamage.class, call ->
                     call.getMethod().getReturnType() == double.class ? 1.0 : Answers.RETURNS_DEFAULTS.answer(call));
             var factory = mockStatic(SkillFactory.class)) {
            cast(factory, 2201004, Element.ICE, 100L, 100L);
            cast(factory, 2211002, Element.ICE, 777L);
            cast(factory, 2221007, Element.ICE, 100L);
            cast(factory, 2221006, Element.LIGHTING, 762L); // 两层雷击四舍五入成 777，被地图拒绝。
            cast(factory, 2221006, Element.LIGHTING, 1000L, 1000L);
            cast(factory, 2201005, Element.LIGHTING, -1350L);
            cast(factory, 2221006, Element.LIGHTING, 1000L);
            // 两层夺取一次，第二发剩一层。暴击基准 1000 × (1.35 + 0.01) × 1.01。
            assertEquals(List.of(200L, 777L, 100L, 777L, 2040L, 1374L, 1000L), requests);
            when(mob.isBuffed(MonsterStatus.MAGIC_IMMUNITY)).thenReturn(true);
            cast(factory, 2201004, Element.ICE, 100L);
            when(mob.isBuffed(MonsterStatus.MAGIC_IMMUNITY)).thenReturn(false);
            cast(factory, 2221006, Element.LIGHTING, 1000L);
            assertEquals(1000L, requests.getLast());
        }
    }
}
