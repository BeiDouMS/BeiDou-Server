package org.gms.server.weather;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.gms.client.AbstractCharacterListener;
import org.gms.client.AbstractCharacterObject;
import org.gms.client.BuffStat;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Stat;
import org.gms.net.opcodes.RecvOpcode;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.net.packet.Packet;
import org.gms.net.server.channel.handlers.WeatherLightningReadyHandler;
import org.gms.server.maps.Foothold;
import org.gms.server.maps.FootholdTree;
import org.gms.server.maps.MapObjectType;
import org.gms.server.maps.MapleMap;
import org.junit.jupiter.api.Test;

import java.awt.Point;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WeatherLightningTest {
    private static final int FIELD = 100020000;

    @Test
    void effectSyncGrantsCapabilityOnlyDuringExposedStorms() {
        try (var skies = mockStatic(WeatherService.class); var visibility = mockStatic(WeatherMapVisibility.class)) {
            visibility.when(() -> WeatherMapVisibility.hasVisibleSky(FIELD)).thenReturn(true);
            skies.when(() -> WeatherService.skyForMap(FIELD)).thenReturn(WeatherProfile.STORM.id());
            byte[] storm = WeatherEffectPackets.syncForMap(FIELD, false).getBytes();
            byte[] town = WeatherEffectPackets.syncForMap(FIELD, true).getBytes();
            assertEquals(0x374A, ByteBuffer.wrap(storm).order(ByteOrder.LITTLE_ENDIAN).getShort());
            assertEquals(storm.length, town.length);
            assertEquals(0x40, storm[4] & 0x40);
            assertEquals(0, town[4] & 0x40);
            assertEquals(storm[4] & ~0x40, town[4]);
            skies.when(() -> WeatherService.skyForMap(FIELD)).thenReturn(WeatherProfile.RAIN.id());
            assertEquals(0, WeatherEffectPackets.syncForMap(FIELD, false).getBytes()[4] & 0x40);
        }
    }

    private static FootholdTree field() {
        FootholdTree tree = new FootholdTree(new Point(-200, -200), new Point(200, 200));
        tree.insert(new Foothold(new Point(-150, 30), new Point(150, 30), 1));
        tree.insert(new Foothold(new Point(-120, -80), new Point(-60, -60), 2));
        tree.insert(new Foothold(new Point(0, -90), new Point(0, 100), 3));
        return tree;
    }

    @Test
    void roofSlopeAndMapGate() {
        FootholdTree tree = field();
        assertEquals(30, tree.firstExposedY(0));
        assertEquals(-70, tree.firstExposedY(-90));
        assertEquals(Integer.MAX_VALUE, tree.firstExposedY(170));
        try (var visibility = mockStatic(WeatherMapVisibility.class)) {
            visibility.when(() -> WeatherMapVisibility.hasVisibleSky(FIELD)).thenReturn(true);
            assertTrue(WeatherLightning.enabled(FIELD, false, WeatherProfile.STORM.id()));
            assertFalse(WeatherLightning.enabled(FIELD, true, WeatherProfile.STORM.id()));
            assertFalse(WeatherLightning.enabled(FIELD, false, WeatherProfile.RAIN.id()));
            assertFalse(WeatherLightning.enabled(FIELD + 1, false, WeatherProfile.STORM.id()));
        }
    }

    private static final class Health extends AbstractCharacterObject {
        Health(int current, int max, AbstractCharacterListener listener) {
            hp = current;
            localMaxHp = max;
            setListener(listener);
        }

        @Override public MapObjectType getType() { return MapObjectType.PLAYER; }
        @Override public void sendSpawnData(Client client) {}
        @Override public void sendDestroyData(Client client) {}
        int announcedHp() { return statUpdates.get(Stat.HP); }
    }

    @Test
    void atomicNonlethalDamageUsesFullHpAndAnnounces() {
        var listener = mock(AbstractCharacterListener.class);
        var dead = new Health(0, 5000, listener);
        assertEquals(-1, dead.takeLightningDamage(() -> true));
        assertEquals(0, dead.getHp());
        assertEquals(0, new Health(1, 5000, listener).takeLightningDamage(() -> true));
        var high = new Health(70000, 70000, listener);
        assertEquals(-1, high.takeLightningDamage(() -> false));
        assertEquals(70000, high.getHp());
        verifyNoInteractions(listener);
        assertEquals(250, high.takeLightningDamage(() -> true));
        assertEquals(69750, high.announcedHp());
        verify(listener).onHpChanged(70000);
        verify(listener).onAnnounceStatPoolUpdate();
        var low = new Health(12, 5000, listener);
        assertEquals(11, low.takeLightningDamage(() -> true));
        assertEquals(1, low.getHp());
        assertEquals(100, new Health(5000, 5000, listener).takeLightningDamage(() -> true));
    }

    private static void ready(Client c, int version, int map, boolean extra) {
        ByteBuf body = Unpooled.buffer().writeByte(version).writeIntLE(map);
        if (extra) body.writeIntLE(99999);
        try {
            new WeatherLightningReadyHandler().handlePacket(new ByteBufInPacket(body), c);
        } finally {
            body.release();
        }
    }

    private record Result(int seq, int kind, int x, int y, int damage) {
        static Result decode(Packet p) {
            ByteBuffer b = ByteBuffer.wrap(p.getBytes()).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(19, b.remaining());
            assertEquals(0x37B0, b.getShort());
            assertEquals(FIELD, b.getInt());
            return new Result(b.getInt(), b.get(), b.getShort(), b.getShort(), b.getInt());
        }
    }

    @Test
    void readyAndLandingRespectAuthorityAndCancellation() {
        assertEquals(0x37B1, RecvOpcode.WEATHER_LIGHTNING_READY.getValue());
        AtomicLong clock = new AtomicLong();
        List<Runnable> work = new ArrayList<>();
        List<Result> sent = new ArrayList<>();
        WeatherLightning strikes = new WeatherLightning(clock::get, (task, delay) -> {
            assertEquals(1350, delay);
            work.add(task);
        });
        Client c = mock(Client.class);
        Character chr = mock(Character.class);
        MapleMap map = mock(MapleMap.class);
        when(c.getPlayer()).thenReturn(chr);
        when(c.isSessionActive()).thenReturn(true);
        when(c.isLoggedIn()).thenReturn(true);
        when(chr.getWeatherLightning()).thenReturn(strikes);
        when(chr.getClient()).thenReturn(c);
        when(chr.isLoggedInWorld()).thenReturn(true);
        when(chr.isAlive()).thenReturn(true);
        when(chr.getChair()).thenReturn(-1);
        when(chr.getBuffedValue(any())).thenReturn(null);
        when(chr.getMap()).thenReturn(map);
        when(chr.getMapId()).thenReturn(FIELD);
        when(map.getId()).thenReturn(FIELD);
        when(map.getCharacterById(0)).thenReturn(chr);
        when(map.getFootholds()).thenReturn(field());
        var hp = new Health(5000, 5000, mock(AbstractCharacterListener.class));
        when(chr.takeLightningDamage(any())).thenAnswer(inv -> hp.takeLightningDamage(
                inv.getArgument(0, BooleanSupplier.class)));
        doAnswer(inv -> { sent.add(Result.decode(inv.getArgument(0))); return null; }).when(c).sendPacket(any());
        Point position = new Point(-90, 30);
        when(chr.getPosition()).thenAnswer(inv -> new Point(position));
        try (var skies = mockStatic(WeatherService.class); var vis = mockStatic(WeatherMapVisibility.class)) {
            vis.when(() -> WeatherMapVisibility.hasVisibleSky(FIELD)).thenReturn(true);
            skies.when(() -> WeatherService.skyForMap(FIELD)).thenReturn(WeatherProfile.STORM.id());
            ready(c, 2, FIELD, false);
            ready(c, 1, FIELD, true);
            ready(c, 1, FIELD + 1, false);
            verify(chr, never()).getWeatherLightning();
            ready(c, 1, FIELD, false); // below an upper platform
            assertTrue(work.isEmpty());
            position.x = 0;
            for (BuffStat protection : List.of(BuffStat.DARKSIGHT, BuffStat.DIVINE_BODY)) {
                clock.addAndGet(16000);
                when(chr.getBuffedValue(protection)).thenReturn(1);
                ready(c, 1, FIELD, false);
                assertTrue(work.isEmpty() && sent.isEmpty());
                when(chr.getBuffedValue(protection)).thenReturn(null);
            }
            for (int i = 0; i < 10; ++i) {
                clock.addAndGet(16000);
                ready(c, 1, FIELD, false);
                ready(c, 1, FIELD, false);
                assertEquals(1, work.size());
                Result marker = sent.removeFirst();
                assertTrue(marker.seq > 0 && Math.abs(marker.x) <= 12);
                assertEquals(30, marker.y);
                assertEquals(0, marker.damage);
                assertEquals(0, marker.kind);
                clock.addAndGet(1350);
                switch (i) {
                    case 1 -> position.x = 85;
                    case 2 -> when(chr.getChair()).thenReturn(0);
                    case 3 -> strikes.leaveMap();
                    case 4 -> when(chr.isHidden()).thenReturn(true);
                    case 5 -> when(chr.isAlive()).thenReturn(false);
                    case 6 -> skies.when(() -> WeatherService.skyForMap(FIELD)).thenReturn(WeatherProfile.CLEAR.id());
                    case 7 -> when(chr.getBuffedValue(BuffStat.DARKSIGHT)).thenReturn(0);
                    case 8 -> when(chr.getBuffedValue(BuffStat.DIVINE_BODY)).thenReturn(1);
                    case 9 -> when(c.isSessionActive()).thenReturn(false);
                }
                Runnable run = work.removeFirst();
                run.run();
                run.run(); // duplicate callback must never produce a second settlement
                if (i < 9) {
                    assertEquals(new Result(marker.seq, i < 2 ? 1 : 2, marker.x, marker.y,
                            i == 0 ? 100 : 0), sent.removeFirst());
                }
                assertTrue(sent.isEmpty());
                assertEquals(4900, hp.getHp());
                position.x = 0;
                when(chr.getChair()).thenReturn(-1);
                when(chr.isHidden()).thenReturn(false);
                when(chr.isAlive()).thenReturn(true);
                when(chr.getBuffedValue(any())).thenReturn(null);
                skies.when(() -> WeatherService.skyForMap(FIELD)).thenReturn(WeatherProfile.STORM.id());
                ready(c, 1, FIELD, false);
                assertTrue(work.isEmpty());
            }
        }
    }
}
