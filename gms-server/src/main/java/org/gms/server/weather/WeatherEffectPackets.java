package org.gms.server.weather;

import org.gms.client.Character;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;
import org.gms.net.packet.Packet;
import org.gms.net.server.world.World;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/**
 * LP_WeatherEffectSync (0x374A) — 天气系统 3.0 行为/物理/战斗摘要同步包。
 *
 * <pre>
 *   short  opcode             0x374A
 *   short  version            配置版本号
 *   byte   flags              bit0=室外 bit1=夜行激化 bit2=打滑 bit3=风偏 bit4=待机动作 bit5=落雷预警 bit6=允许服务端落雷 bit7=暴雪步行速度减10点
 *   short  physMeleeMul       近战物理倍率 ×1000
 *   short  physRangedMul      远程物理倍率 ×1000
 *   short  windRangedDelta    顺逆风远程修正 ×1000
 *   short  mobSpeedMul        室外怪物移速/动画节拍 ×1000
 *   short  expMul             经验倍率 ×1000
 *   short  dropMul            掉率倍率 ×1000
 *   short  slipScale          地面打滑缩放 ×1000
 *   short  windScale          风力物理缩放 ×1000
 *   byte   activeStatusCode   主导环境微状态 0..5
 *   string hudSummary         GBK 编码的实时增减伤/经验简述（HUD 直接展示）
 * </pre>
 */
public final class WeatherEffectPackets {
    public static final int SERVER_LIGHTNING = 0x40;
    public static final int BLIZZARD_SLOW = 0x80;

    private WeatherEffectPackets() {
    }

    public static Packet syncForMap(int mapId, boolean townSafe) {
        WeatherBehaviorManager.EffectiveBehavior eff = WeatherBehaviorManager.effectiveForMap(mapId);
        final int sky = WeatherService.skyForMap(mapId);
        final int minute = WeatherService.minuteOfDay();
        final boolean night = WeatherService.isNight();
        final LocalDate today = LocalDate.now();
        final WeatherRegion region = WeatherRegion.forMap(mapId);

        OutPacket p = OutPacket.create(SendOpcode.WEATHER_EFFECT_SYNC);
        p.writeShort(WeatherBehaviorManager.version());
        // 旧版临时 SPEED 道具会与加速争用增益槽。改成只读天气状态，换图和雪停即时解除。
        int flags = eff.flags();
        if (WeatherLightning.enabled(mapId, townSafe, sky)) {
            flags |= SERVER_LIGHTNING;
        }
        if (eff.outdoor() && sky == WeatherProfile.BLIZZARD.id()) {
            flags |= BLIZZARD_SLOW;
        }
        p.writeByte(flags);
        p.writeShort(toMilli(eff.physMeleeMul()));
        p.writeShort(toMilli(eff.physRangedMul()));
        p.writeShort(toMilli(eff.windRangedDelta()));
        p.writeShort(toMilli(eff.mobSpeedMul()));
        p.writeShort(toMilli(eff.expMul()));
        p.writeShort(toMilli(eff.dropMul()));
        p.writeShort(toMilli(eff.slipScale()));
        p.writeShort(toMilli(eff.windScale()));
        p.writeByte(eff.statusCode());
        p.writeString(eff.hudSummary() == null ? "" : eff.hudSummary());

        // 2026-12-23 天气系统 3.5 扩展尾段（参考图同款信息卡所需权威数据）
        final int tempTenths = WeatherClimate.temperatureTenths(mapId, sky, minute, today);
        final int accumStage = WeatherClimate.accumStage(sky, WeatherService.skyElapsedSecForMap(mapId));
        final int tagMask = WeatherClimate.statusTagMask(sky, night, accumStage, tempTenths);
        p.writeInt(WeatherService.remainingRollSeconds());
        p.writeShort(tempTenths);
        p.writeByte(WeatherClimate.humidityPercent(mapId, sky, minute));
        p.writeByte(WeatherClimate.solarTermIndex(today));
        p.writeByte(WeatherClimate.moonPhase(today));
        p.writeByte(WeatherService.forecastForMap(mapId, 0));
        p.writeByte(WeatherService.forecastForMap(mapId, 1));
        p.writeByte(townSafe ? 1 : 0);
        p.writeShort(WeatherClimate.spawnIntervalDeltaPct(sky, night));
        p.writeShort(WeatherClimate.spawnDensityDeltaPct(sky, night));
        p.writeString(WeatherClimate.biomeName(region));
        p.writeString(WeatherBehaviorManager.buildBuffSummary(mapId, eff));
        p.writeString(WeatherBehaviorManager.buildNerfSummary(mapId, eff));
        p.writeString(WeatherBehaviorManager.buildMobModSummary(sky, night, eff));
        // 2026-12-23 Phase 2 尾段：累积阶段(0..2) + 通用状态标签位掩码(bit0..5)
        p.writeByte(accumStage);
        p.writeByte(tagMask);
        return p;
    }

    public static Packet syncForMap(int mapId) {
        return syncForMap(mapId, false);
    }

    public static void sendTo(Character chr) {
        if (chr == null || chr.getClient() == null) {
            return;
        }
        boolean townSafe = chr.getMap() == null || chr.getMap().isTown();
        chr.sendPacket(syncForMap(chr.getMapId(), townSafe));
    }

    public static void broadcast(World world) {
        if (world == null) {
            return;
        }
        var storage = world.getPlayerStorage();
        if (storage == null) {
            return;
        }
        // 地图可独立指定气候，城镇保护也依赖地图实例。
        record Key(int mapId, boolean townSafe) {}
        final Map<Key, Packet> cache = new HashMap<>();
        for (Character chr : storage.getAllCharacters()) {
            try {
                if (chr == null || !chr.isLoggedInWorld()) {
                    continue;
                }
                final int mapId = chr.getMapId();
                var map = chr.getMap();
                final boolean townSafe = map == null || map.isTown();
                final Key key = new Key(mapId, townSafe);
                chr.sendPacket(cache.computeIfAbsent(key, k -> syncForMap(k.mapId(), k.townSafe())));
            } catch (Exception ignored) {
                // 单连接异常不影响全服广播
            }
        }
    }

    static Packet lightning(int mapId, int seq, int kind, int x, int y, int damage) {
        OutPacket p = OutPacket.create(SendOpcode.WEATHER_LIGHTNING);
        p.writeInt(mapId);
        p.writeInt(seq);
        p.writeByte(kind);
        p.writeShort(x);
        p.writeShort(y);
        p.writeInt(kind == WeatherLightning.IMPACT ? damage : 0);
        return p;
    }

    private static int toMilli(double mul) {
        return (int) Math.round(mul * 1000.0);
    }
}
