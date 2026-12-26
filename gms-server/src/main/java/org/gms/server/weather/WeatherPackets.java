/*
    This file is part of a Maple Story Server and is redistributed under the
    licence below

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as
    published by the Free Software Foundation version 3 as published by
    the Free Software Foundation. You may not use, modify or distribute
    this program under any other version of the GNU Affero General Public
    License.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.

    s9: 暴雪步速复用 0x374A，夜行遭遇按地图实例刷新。
*/
package org.gms.server.weather;

import org.gms.client.Character;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;
import org.gms.net.packet.Packet;
import org.gms.net.server.world.World;
import org.gms.server.maps.MapleMap;

import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * LP_WeatherSync (0x373D): the world's sky state, for {@code client/weather.cpp}.
 *
 * <p>The v83 client has no day/night system and no concept of world weather, so every
 * byte here is a side channel. The packet is a RE-SYNC, not a tick.
 *
 * <pre>
 *   short  opcode            0x373D
 *   short  minuteOfDay       0..1439, in-game minutes past midnight
 *   int    msPerGameMinute   real ms per in-game minute
 *   byte   sky
 *   byte   flags             bit0 = snap, bit1 = frozen, bit2 = baresky
 *   int    skyElapsedSec     how long this sky has held, for ground accumulation
 *   byte   tintR / tintG / tintB   the region's night colour
 *   short  rainbowSecsLeft
 *   byte   palette            client-owned dusk/night palette id
 *   int    skyElapsedMs       exact sky age
 *   int    skyToken           seed for that sky occurrence
 * </pre>
 *
 * <p>Twenty-eight bytes including the opcode. Fixed size, no strings, no counts.
 */
public final class WeatherPackets {

    private WeatherPackets() {
    }

    /** The state over a given map. {@code snap} suppresses the client-side fade. */
    public static Packet weatherSync(int mapId, boolean snap) {
        int flags = 0;
        if (snap) {
            flags |= WeatherService.FLAG_SNAP;
        }
        // 2026-11-23: 只有 freeze 才发 FROZEN；flow（跳到时刻后继续走）不发，
        // 否则客户端收到 FROZEN 会停掉本地时钟，与"时间逐渐增加"矛盾。
        if (WeatherService.isTimeFrozen()) {
            flags |= WeatherService.FLAG_FROZEN;
        }
        if (WeatherService.isBareSky()) {
            flags |= WeatherService.FLAG_BARESKY;
        }
        // 2026-11-23 V2 P0: 时段档(bit3-4) + 冷热季(bit5)，不改包长。
        flags |= WeatherService.v2FlagBits();
        OutPacket p = OutPacket.create(SendOpcode.WEATHER_SYNC);
        p.writeShort(WeatherService.minuteOfDay());
        p.writeInt(WeatherService.msPerGameMinute());
        p.writeByte(WeatherService.skyForMap(mapId));
        p.writeByte(flags);
        p.writeInt(WeatherService.skyElapsedSecForMap(mapId));
        final int tint = WeatherService.tintForMap(mapId);
        p.writeByte((tint >> 16) & 0xFF);
        p.writeByte((tint >> 8) & 0xFF);
        p.writeByte(tint & 0xFF);
        p.writeShort(WeatherService.rainbowSecsLeftForMap(mapId));
        p.writeByte(WeatherService.paletteForMap(mapId));
        p.writeInt(WeatherService.skyElapsedMillisForMap(mapId));
        p.writeInt(WeatherService.skyTokenForMap(mapId));
        return p;
    }

    /** Push the current sky to one player, snapped. Used on map entry. */
    public static void sendTo(Character chr) {
        if (chr == null || chr.getClient() == null) {
            return;
        }
        chr.sendPacket(weatherSync(chr.getMapId(), true));
        WeatherEffectPackets.sendTo(chr);
    }

    /**
     * Push the current sky to everyone in a world. Each send is individually guarded:
     * one bad client must not cost the rest of the world its sky.
     */
    public static void broadcast(World world, boolean snap) {
        if (world == null) {
            return;
        }
        var storage = world.getPlayerStorage();
        if (storage == null) {
            return;
        }
        // 同一地区可配置不同的气候。保留同图缓存，禁止将一张图的暴雪同步给另一张。
        final Map<Integer, Packet> byMap = new HashMap<>();
        final Set<MapleMap> occupied = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Character chr : storage.getAllCharacters()) {
            try {
                if (chr == null || !chr.isLoggedInWorld()) {
                    continue;
                }
                final int mapId = chr.getMapId();
                MapleMap map = chr.getMap();
                if (map != null && map.getId() == mapId) {
                    occupied.add(map);
                }
                chr.sendPacket(byMap.computeIfAbsent(mapId, id -> weatherSync(id, snap)));
            } catch (Exception e) {
                // one unhappy client must not cost the rest of the world its sky
            }
        }
        WeatherEffectPackets.broadcast(world);
        for (MapleMap map : occupied) {
            map.refreshNocturnalMobs();
        }
    }
}
