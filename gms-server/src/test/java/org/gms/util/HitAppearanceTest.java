package org.gms.util;

import org.gms.client.Character;
import org.gms.net.packet.Packet;
import org.gms.server.maps.MapleMap;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HitAppearanceTest {
    private static ByteBuffer read(Packet packet) {
        return ByteBuffer.wrap(packet.getBytes()).order(ByteOrder.LITTLE_ENDIAN).position(2);
    }

    @Test void onlyInstantHitsAddTheFinalMarkerAfterSkin() {
        var direct = read(PacketCreator.elementBonusDamage(22, 55, (byte) 1, (byte) 3, 19, (byte) 0, 2, true));
        assertEquals(28, direct.remaining());
        assertEquals(HitAppearance.VERSION, direct.position(21).getInt());
        assertEquals(2, direct.getInt());
        assertEquals(1, direct.get());
        assertFalse(direct.hasRemaining());
    }

    @Test void mainAndBonusHaveIndependentAttackerAndSkin() {
        for (int skin : new int[]{0, 1, 2}) {
            int owner = 80 + skin;
            long amount = 5_000_000_000L;
            var main = read(PacketCreator.skillHit(88, amount, skin, owner, (byte) 2, (byte) 4));
            assertEquals(39, main.remaining());
            assertEquals(88, main.getInt());
            assertEquals(skin, main.position(19).getInt());
            assertEquals(HitAppearance.VERSION, main.getInt());
            assertEquals(owner, main.getInt());
            assertEquals(amount, main.getLong());
            assertEquals(2, main.get());
            assertEquals(4, main.get());
            var bonus = read(PacketCreator.elementBonusDamage(owner, 88, (byte) 1, (byte) 3,
                    35L, (byte) 0, skin));
            assertEquals(27, bonus.remaining());
            assertEquals(owner, bonus.getInt());
            assertEquals(88, bonus.getInt());
            assertEquals(HitAppearance.VERSION, bonus.position(21).getInt());
            assertEquals(skin, bonus.getInt());
        }
        assertEquals(19, read(PacketCreator.elementBonusDamage(1, 2, (byte) 1,
                (byte) 0, 1L, (byte) 0)).remaining());
        assertEquals(21, read(PacketCreator.damageMonster(2, 1L, 3)).remaining());
    }

    @Test void coinDropsDoNotDisplaceTheMonsterFromTheElementList() {
        var owner = mock(Character.class);
        when(owner.getId()).thenReturn(22);
        when(owner.getMap()).thenReturn(mock(MapleMap.class));
        var lines = new LinkedHashMap<Integer, List<Long>>();
        for (int id = 100; id < 120; id++) lines.put(id, null);
        lines.put(88, List.of(15L));
        var packet = read(PacketCreator.closeRangeAttack(owner, 0, 0, 0, 17, lines, 1, 0, 0));
        assertEquals(HitAppearance.VERSION, packet.position(packet.limit() - 15).getInt());
        assertEquals(0, packet.getInt());
        assertEquals(1, packet.get());
        assertEquals(88, packet.getInt());
        assertEquals(0, packet.getShort());
    }

    @Test void allObserverPathsKeepTheLegacyChargeBeforeTheAppearance() {
        var owner = mock(Character.class);
        when(owner.getId()).thenReturn(22);
        when(owner.getDamageSkin()).thenReturn(5);
        var lines = Map.of(55, List.of(755L));
        var melee = read(PacketCreator.closeRangeAttack(owner, 0, 0, 0, 17, lines, 1, 0, 0));
        var ranged = read(PacketCreator.rangedAttack(owner, 0, 0, 0, 17, 12, lines, 1, 0, 0));
        var magic = read(PacketCreator.magicAttack(owner, 0, 0, 0, 17, lines, 633, 1, 0, 0));
        assertEquals(melee.limit() + 4, ranged.limit());
        assertEquals(0, ranged.getInt(ranged.limit() - 13));
        assertEquals(633, magic.getInt(magic.limit() - 13));
        for (var b : List.of(melee, ranged, magic)) {
            assertEquals(22, b.getInt());
            assertEquals(HitAppearance.VERSION, b.position(b.limit() - 9).getInt());
            assertEquals(5, b.getInt());
            assertEquals(0, b.get());
        }
    }
}
