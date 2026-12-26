package org.gms.support;

import io.netty.buffer.Unpooled;
import org.gms.client.BuffStat;
import org.gms.client.CannoneerSlumber;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Job;
import org.gms.combat.element.ElementalEnchantService;
import org.gms.combat.stat.CombatStatProfile;
import org.gms.config.DamageLinesConfig;
import org.gms.manager.ServerManager;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.net.server.Server;
import org.gms.net.server.channel.handlers.CloseRangeDamageHandler;
import org.gms.server.StatEffect;
import org.gms.server.VSkillAuras;
import org.gms.server.VSkillCast;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterHit;
import org.gms.server.life.MonsterStats;
import org.gms.server.maps.MapleMap;
import org.gms.service.VCoreEvents;
import org.gms.service.VCoreService;
import org.springframework.context.ApplicationContext;

import java.awt.Point;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.mockito.Mockito.*;

/** 仅提供离线地图、服务器时间和目标。技能授权与等级由各测试提供。 */
public abstract class HexaMeleeFixture {
    protected static final int HERO = 1141500;
    protected final MapleMap map = mock(MapleMap.class);
    protected final Monster target = mock(Monster.class);
    private final AtomicBoolean cooling = new AtomicBoolean();

    protected void prepareCombat(Client client, Character hero, StatEffect effect) throws ClassNotFoundException {
        try (var manager = mockStatic(ServerManager.class)) {
            manager.when(ServerManager::getApplicationContext).thenReturn(mock(ApplicationContext.class));
            Class.forName(Server.class.getName());
        }
        OfflineHitFeedback.install(map);
        when(client.getPlayer()).thenReturn(hero);
        doReturn(client).when(hero).getClient();
        doReturn(Job.HERO).when(hero).getJob();
        doReturn(true).when(hero).isAlive();
        doReturn(map).when(hero).getMap();
        doReturn(new Point(90, 120)).when(hero).getPosition();
        doReturn(null).when(hero).getBuffedValue(any(BuffStat.class));
        doReturn(CombatStatProfile.EMPTY).when(hero).getCombatStatProfile();
        doReturn(10_000L).when(hero).computeEffectiveDamageCap();
        doReturn(1000).when(hero).calculateMaxBaseDamage(anyInt());
        doReturn(new CannoneerSlumber()).when(hero).cannonSlumber();
        doAnswer(i -> cooling.get()).when(hero).skillIsCooling(HERO);
        doAnswer(i -> { cooling.set(true); return null; })
                .when(hero).addCooldown(eq(HERO), anyLong(), eq(360_000L));
        when(map.getCharacterById(hero.getId())).thenReturn(hero);
        when(map.getMonsterByOid(9)).thenReturn(target);
        when(target.getObjectId()).thenReturn(9);
        when(target.isAlive()).thenReturn(true);
        when(target.getHp()).thenReturn(1000L);
        var stats = mock(MonsterStats.class);
        when(stats.hasBbox()).thenReturn(true);
        when(target.getStats()).thenReturn(stats);
        when(target.getPosition()).thenReturn(new Point(95, 120));
        when(map.hitMonster(eq(hero), eq(target), anyLong()))
                .thenAnswer(i -> MonsterHit.applied(i.getArgument(2), false));
        when(effect.getMobCount(hero)).thenReturn(1);
        when(effect.getAttackCount(hero)).thenReturn(2);
        when(effect.getCooldown()).thenReturn(360);
        when(effect.getDamage()).thenReturn(100);
        when(effect.canPayVSkillCost(hero)).thenReturn(true);
        when(effect.applyTo(hero)).thenReturn(true);
    }

    // XY 单击英雄六转直接发近战包，两段只对应一次施法。
    protected static int attack(Client client, int count) {
        var data = Unpooled.buffer(80);
        try (var server = mockStatic(Server.class);
             var matrix = mockStatic(VCoreService.class);
             var events = mockStatic(VCoreEvents.class);
             var casts = mockStatic(VSkillCast.class);
             var auras = mockStatic(VSkillAuras.class);
             var elements = mockStatic(ElementalEnchantService.class)) {
            matrix.when(() -> VCoreService.effectiveSkillLevel(anyInt(), anyInt(), anyInt()))
                    .thenAnswer(call -> call.getArgument(2));
            server.when(Server::getInstance).thenReturn(mock(Server.class));
            data.writeByte(0).writeByte(count).writeIntLE(HERO).writeZero(8)
                    .writeZero(4).writeByte(4).writeZero(4).writeIntLE(9).writeZero(14);
            for (int damage : new int[]{22, 38}) {
                data.writeIntLE(damage);
                if (DamageLinesConfig.isLongLines()) data.writeLongLE(damage);
            }
            data.writeZero(4);
            new CloseRangeDamageHandler().handlePacket(new ByteBufInPacket(data), client);
            return data.readerIndex();
        } finally {
            data.release();
        }
    }
}
