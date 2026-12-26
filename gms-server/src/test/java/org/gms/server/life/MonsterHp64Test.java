package org.gms.server.life;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.Packet;
import org.gms.net.server.world.World;
import org.gms.provider.Data;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;

import java.awt.Point;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class MonsterHp64Test {
    private static MonsterStats vonBon() {
        var stats = new MonsterStats();
        stats.setHp(2_100_000_000L);
        stats.setBoss(true);
        stats.setLevel(120);
        stats.setTagColor(1);
        stats.setTagBgColor(5);
        return stats;
    }

    @Test void rawMaxHpSurvivesLegacyIntProviderAndTemplateCopy() {
        Data info = mock(Data.class), field = mock(Data.class);
        when(info.getChildByPath("maxHP")).thenReturn(field);
        for (long hp : new long[]{66_000_000, 2_100_000_000, 2_147_483_648L, 9_381_000_111L, Long.MAX_VALUE}) {
            when(field.getAttributeValue("value")).thenReturn(Long.toString(hp));
            var stats = vonBon();
            stats.setHp(MonsterStats.readMaxHp(info));
            var instance = new Monster(8910100, stats);
            assertEquals(hp, instance.getHp());
            assertEquals(hp, instance.getMaxHp());
            assertEquals(hp, instance.getMobMaxHp());
        }
        verify(field, never()).getData();
        when(field.getAttributeValue("value")).thenReturn(null);
        when(field.getData()).thenReturn(3_000_000_000L, "9381000111", "bad");
        assertEquals(3_000_000_000L, MonsterStats.readMaxHp(info));
        assertEquals(9_381_000_111L, MonsterStats.readMaxHp(info));
        assertEquals(0, MonsterStats.readMaxHp(info));
    }

    @Test void placeholdersNeverInventHpButAllowAnExplicitOverride() {
        Data info = mock(Data.class), field = mock(Data.class);
        when(info.getChildByPath("maxHP")).thenReturn(field);
        for (String value : new String[]{"????", "0", "-1", "", "9223372036854775808"}) {
            when(field.getAttributeValue("value")).thenReturn(value);
            var stats = vonBon();
            stats.setHp(MonsterStats.readMaxHp(info));
            stats.changeable = true;
            var boss = new Monster(8910100, stats);
            assertFalse(boss.isAlive());
            assertFalse(boss.hasBossHPBar());
            assertEquals(MonsterHit.NONE, boss.hit(null, 1, false, -1));
            boss.setOverrideStats(new OverrideMonsterStats(9_381_000_111L, 1, 0));
            boss.changeDifficulty(1, false);
            assertTrue(boss.hasBossHPBar());
            checkGauge(boss.makeBossHPBarPacket(), 9_381_000_111L, 9_381_000_111L);
        }
    }

    private static void checkGauge(Packet packet, long current, long maximum) {
        checkGauge(packet, current, maximum, 0);
    }

    private static void checkGauge(Packet packet, long current, long maximum, int objectId) {
        var wire = ByteBuffer.wrap(packet.getBytes()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(SendOpcode.FIELD_EFFECT.getValue(), wire.getShort());
        assertEquals(5, wire.get());
        assertEquals(8910100, wire.getInt());
        int legacy = wire.getInt();
        assertEquals(Integer.MAX_VALUE, wire.getInt());
        if (current == 0) assertEquals(0, legacy);
        else if (current == maximum) assertEquals(Integer.MAX_VALUE, legacy);
        else assertTrue(legacy > 0 && legacy < Integer.MAX_VALUE);
        assertEquals(1, wire.get());
        assertEquals(5, wire.get());
        if (objectId > 0) {
            assertEquals(0x3144494F, wire.getInt());
            assertEquals(objectId, wire.getInt());
        }
        assertEquals(0x34365048, wire.getInt());
        assertEquals(current, wire.getLong());
        assertEquals(maximum, wire.getLong());
        assertFalse(wire.hasRemaining());
    }

    @Test void mapOverrideDebitsActualMonsterAndBroadcastsExactHpThroughDeath() {
        var field = mock(MapleMap.class);
        var player = mock(Character.class);
        when(player.getId()).thenReturn(2);
        when(player.getMap()).thenReturn(field);
        var base = vonBon();
        var boss = new Monster(8910100, base);
        var listener = mock(MonsterListener.class);
        boss.addListener(listener);
        boss.setMap(field);
        boss.setPosition(new Point(489, 454));
        boss.setObjectId(42);
        when(field.getMonsterByOid(42)).thenReturn(boss);
        doCallRealMethod().when(field).hitMonster(eq(player), eq(boss), anyLong(), anyBoolean());
        long maximum = 9_381_000_111L;
        boss.setOverrideStats(new OverrideMonsterStats(maximum, 1, 0));
        assertEquals(2_100_000_000L, base.getHp());
        assertEquals(maximum, boss.getMaxHp());
        checkGauge(boss.makeBossHPBarPacket(), maximum, maximum, 42);
        assertEquals(MonsterHit.applied(3_000_000_000L, false), field.hitMonster(player, boss, 3_000_000_000L, false));
        assertEquals(6_381_000_111L, boss.getHp());
        assertEquals(MonsterHit.applied(6_381_000_110L, false), field.hitMonster(player, boss, Long.MAX_VALUE, true));
        assertEquals(1, boss.getHp());
        assertEquals(MonsterHit.applied(1, true), field.hitMonster(player, boss, Long.MAX_VALUE, false));
        assertEquals(MonsterHit.NONE, field.hitMonster(player, boss, 1, false));
        assertEquals(Map.of(2, maximum), boss.getTakenDamageSnapshot());
        verify(field, times(1)).killMonster(boss, player, true);
        verify(listener).monsterDamaged64(player, 3_000_000_000L);
        verify(listener).monsterDamaged64(player, 6_381_000_110L);
        verify(listener).monsterDamaged(player, 1);
        var packets = ArgumentCaptor.forClass(Packet.class);
        verify(field, times(3)).broadcastBossHpMessage(eq(boss), eq(boss.hashCode()), packets.capture(), any(Point.class));
        var sent = packets.getAllValues();
        checkGauge(sent.get(0), 6_381_000_111L, maximum, 42);
        checkGauge(sent.get(1), 1, maximum, 42);
        checkGauge(sent.get(2), 0, maximum, 42);
    }

    @Test void overrideHealingAndPercentageNeverWrapOrFallBackToTemplate() {
        var boss = new Monster(8910100, vonBon());
        boss.setOverrideStats(new OverrideMonsterStats(Long.MAX_VALUE, 1, 0));
        assertEquals(100, boss.getHpPercent());
        boss.addHp(-1);
        assertEquals(99, boss.getHpPercent());
        checkGauge(boss.makeBossHPBarPacket(), Long.MAX_VALUE - 1, Long.MAX_VALUE);
        assertEquals(1L, boss.applyAndGetHpDamage(Long.MIN_VALUE, false));
        assertEquals(Long.MAX_VALUE, boss.getHp());
        boss.setStartingHp(5_000_000_000L);
        assertEquals(5_000_000_000L, boss.getMaxHp());
        boss.addHp(-1_000_000_000L);
        assertEquals(80, boss.getHpPercent());
        var map = mock(MapleMap.class);
        boss.setMap(map);
        boss.setPosition(new Point(0, 0));
        boss.heal(1_500_000_000, 0);
        assertEquals(5_000_000_000L, boss.getHp());
        var wire = ArgumentCaptor.forClass(Packet.class);
        verify(map).broadcastBossHpMessage(eq(boss), eq(boss.hashCode()), wire.capture(), any(Point.class));
        checkGauge(wire.getValue(), 5_000_000_000L, 5_000_000_000L);
    }

    @Test void changedLevelUsesLongBossHealth() {
        var stats = vonBon();
        stats.changeable = true;
        var boss = new Monster(8910100, stats);
        boss.changeLevel(240, false);
        assertEquals(4_200_000_000L, boss.getMaxHp());
        assertEquals(boss.getMaxHp(), boss.getHp());
    }

    private static Data gaugeInfo(int color, int background) {
        Data info = mock(Data.class), front = mock(Data.class), back = mock(Data.class);
        when(info.getChildByPath("hpTagColor")).thenReturn(front);
        when(info.getChildByPath("hpTagBgcolor")).thenReturn(back);
        when(front.getData()).thenReturn(color);
        when(back.getData()).thenReturn(background);
        return info;
    }

    @Test void onlyUncoloredPierrePhaseInheritsTheMainPortraitsColors() {
        var primary = mock(Data.class);
        var info = gaugeInfo(4, 2);
        when(primary.getChildByPath("info")).thenReturn(info);
        var empty = gaugeInfo(0, 0);
        var portraits = Set.of(8900100, 8900101);
        var phase = new MonsterStats();
        phase.setBoss(true);
        phase.setHp(315_000_000);
        phase.loadGauge(8900101, empty, portraits, id -> id == 8900100 ? primary : null);
        var mob = new Monster(8900101, phase);
        assertTrue(mob.hasBossHPBar());
        assertEquals(4, phase.getTagColor());
        assertEquals(2, phase.getTagBgColor());
        var nativeColor = gaugeInfo(1, 5);
        phase.loadGauge(8900101, nativeColor, portraits, id -> fail("existing color overwritten"));
        assertEquals(1, phase.getTagColor());
        for (int id : new int[]{8900101, 8900103, 8920106, 100100}) {
            var other = new MonsterStats();
            other.setBoss(id != 8900101);
            other.loadGauge(id, empty, portraits, ignored -> fail("unexpected fallback"));
            assertFalse(new Monster(id, other).hasBossHPBar());
        }
    }

    @Test void phaseChangeAndRetirementBypassTargetCooldownWithoutStealingFocus() {
        var player = mock(Character.class);
        var world = mock(World.class);
        when(player.getTargetHpBarHash()).thenReturn(11);
        when(player.getTargetHpBarTime()).thenReturn(System.currentTimeMillis());
        when(world.registerDisabledServerMessage(anyInt())).thenReturn(true);
        var client = spy(Client.createChannelClient(1, "local", null, 0, 1));
        client.setPlayer(player);
        doReturn(world).when(client).getWorldServer();
        doNothing().when(client).sendPacket(any());
        var boss = new Monster(8900101, vonBon());
        var packet = boss.makeBossHPBarPacket();
        client.announceBossHpBar(boss, 12, packet);
        verify(client).sendPacket(packet);
        verify(player).setTargetHpBarHash(12);
        var unrelated = new Monster(8910100, vonBon());
        var denied = unrelated.makeBossHPBarPacket();
        client.announceBossHpBar(unrelated, 13, denied);
        verify(client, never()).sendPacket(denied);
        boss.disposeMapObject();
        var clear = boss.makeBossHPBarPacket();
        client.announceBossHpBar(boss, 12, clear);
        verify(client).sendPacket(argThat(p -> Arrays.equals(p.getBytes(), clear.getBytes())));
        verify(player, times(1)).setTargetHpBarHash(anyInt());
        verify(player, times(1)).setTargetHpBarTime(anyLong());
    }
}
