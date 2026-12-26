package org.gms.server.weather;

import java.time.LocalDate;

/**
 * 天气系统 3.5 气候生态演算器（2026-12-23）。
 *
 * <p>提供 24 节气、月相、生物群系、动态环境温度(0.1°C)与湿度(%)、
 * 以及刷怪生态修正（刷新间隔/密度），全服务端权威演算并通过 0x374A 同步给客户端。
 */
public final class WeatherClimate {

    private WeatherClimate() {
    }

    /** 24 节气顺序：0=小寒(1/5) .. 23=冬至(12/22)，按公历月日近似误差 <= 1 天。 */
    private static final int[] TERM_MMDD = {
            105, 120, 204, 219, 305, 320, 404, 420,
            505, 521, 605, 621, 707, 722, 807, 823,
            907, 923, 1008, 1023, 1107, 1122, 1207, 1222
    };

    public static int solarTermIndex(LocalDate date) {
        LocalDate d = date == null ? LocalDate.now() : date;
        int mmdd = d.getMonthValue() * 100 + d.getDayOfMonth();
        int idx = 23; // 1月1日~4日仍在冬至区间
        for (int i = 0; i < TERM_MMDD.length; i++) {
            if (mmdd >= TERM_MMDD[i]) {
                idx = i;
            }
        }
        return idx;
    }

    /** 月相 0..7（8态阴晴圆缺）：0新月(朔) 1蛾眉月 2上弦月 3盈凸月 4满月(望) 5亏凸月 6下弦月 7残月。 */
    public static int moonPhase(LocalDate date) {
        LocalDate d = date == null ? LocalDate.now() : date;
        long days = d.toEpochDay() - 19733L; // 2024-01-11 新月参考日
        double cycle = ((days % 29.53) + 29.53) % 29.53;
        int phase = (int) Math.floor((cycle / 29.53) * 8.0);
        return Math.max(0, Math.min(7, phase));
    }

    /** 区域 → 生物群系中文名（供客户端参考图同款信息卡显示）。 */
    public static String biomeName(WeatherRegion region) {
        if (region == null) {
            return "温带林野";
        }
        return switch (region) {
            case EL_NATH, RIEN -> "极地雪原";
            case ARIANT, MAGATIA -> "炽热沙漠";
            case PERION -> "荒原高地";
            case AQUA_ROAD, FLORINA, LITH_HARBOUR, NAUTILUS -> "海岸水域";
            case ELLINIA, ELLIN_FOREST, SLEEPYWOOD -> "幽暗密林";
            case LEAFRE -> "龙谷林野";
            case ORBIS, TEMPLE_OF_TIME, EREVE -> "云端天空";
            case KERNING_CITY, SHOWA, NEW_LEAF_CITY -> "都市街区";
            case LUDIBRIUM -> "玩具城域";
            case MU_LUNG, MUSHROOM_SHRINE, ZIPANGU, FORMOSA -> "东方山林";
            default -> "温带林野";
        };
    }

    /**
     * 动态演算环境温度（单位：0.1°C，例如 5 = 0.5°C，-45 = -4.5°C）。
     * 综合：生物群系基温 + 季节温差 + 昼夜正弦温差（04:00 最低、14:00 最高）+ 当前天气降温/升温。
     */
    public static int temperatureTenths(int mapId, int sky, int minuteOfDay, LocalDate date) {
        WeatherRegion region = WeatherRegion.forMap(mapId);
        double base = switch (region) {
            case EL_NATH, RIEN -> -6.5;
            case ARIANT, MAGATIA -> 24.0;
            case PERION -> 17.5;
            case AQUA_ROAD, FLORINA, LITH_HARBOUR, NAUTILUS -> 16.0;
            case ORBIS, TEMPLE_OF_TIME -> 9.5;
            case ELLINIA, ELLIN_FOREST, SLEEPYWOOD -> 12.5;
            default -> 14.0;
        };

        // 季节基准偏移（按公历月平滑余弦：7月最热 +8.5°C，1月最冷 -8.5°C）
        LocalDate d = date == null ? LocalDate.now() : date;
        double monthAngle = ((d.getMonthValue() - 1) + (d.getDayOfMonth() / 30.0) - 6.5) * (Math.PI / 6.0);
        double seasonOffset = Math.cos(monthAngle) * 8.5;
        if (region == WeatherRegion.EL_NATH || region == WeatherRegion.RIEN) {
            seasonOffset *= 0.45; // 极地常年偏冷
        } else if (region == WeatherRegion.ARIANT || region == WeatherRegion.MAGATIA) {
            seasonOffset *= 0.65;
        }

        // 昼夜温差（沙漠温差大，其余温和）
        double dayAmp = (region == WeatherRegion.ARIANT || region == WeatherRegion.MAGATIA) ? 9.5 : 4.2;
        double dayRad = ((minuteOfDay - 840.0) / 1440.0) * 2.0 * Math.PI; // 14:00 = 840 min 峰值
        double diurnal = Math.cos(dayRad) * dayAmp;

        // 天气修正
        double skyOffset = switch (sky) {
            case 0 -> 1.8;   // CLEAR
            case 1 -> -2.2;  // RAIN
            case 2 -> -4.8;  // SNOW
            case 3 -> -1.0;  // OVERCAST
            case 4 -> -3.5;  // STORM
            case 5 -> -7.5;  // BLIZZARD
            case 6 -> -0.8;  // LEAVES
            case 7 -> 0.5;   // BLOSSOM
            case 8 -> 3.0;   // SANDSTORM
            default -> 0.0;
        };

        double temp = base + seasonOffset + diurnal + skyOffset;
        temp = Math.max(-25.0, Math.min(45.0, temp));
        return (int) Math.round(temp * 10.0);
    }

    /** 动态演算环境相对湿度（0..100%）。 */
    public static int humidityPercent(int mapId, int sky, int minuteOfDay) {
        WeatherRegion region = WeatherRegion.forMap(mapId);
        int base = switch (region) {
            case ARIANT, MAGATIA, PERION -> 24;
            case AQUA_ROAD, FLORINA, LITH_HARBOUR, NAUTILUS -> 68;
            case ELLINIA, ELLIN_FOREST, SLEEPYWOOD -> 62;
            case EL_NATH, RIEN -> 48;
            default -> 50;
        };
        int skyDelta = switch (sky) {
            case 0 -> -10;
            case 1 -> 28;
            case 2 -> 8;
            case 3 -> 12;
            case 4 -> 36;
            case 5 -> 16;
            case 8 -> -18;
            default -> 0;
        };
        // 夜间湿度略高
        int nightDelta = (minuteOfDay >= 1140 || minuteOfDay < 360) ? 8 : -4;
        return Math.max(10, Math.min(98, base + skyDelta + nightDelta));
    }

    /** 刷怪刷新间隔修正百分比（+正数=刷新变慢，-负数=刷新加快）。 */
    public static int spawnIntervalDeltaPct(int sky, boolean night) {
        int delta = switch (sky) {
            case 2 -> 5;    // 微雪/雪：刷新间隔 +5%
            case 5 -> 10;   // 暴雪：+10%
            case 4 -> -5;   // 雷暴：-5%
            case 8 -> 5;    // 沙尘暴：+5%
            default -> 0;
        };
        if (night) {
            delta -= 8;     // 深夜夜行激化：刷新更快
        }
        return delta;
    }

    /** 刷怪密度修正百分比（+正数=更密集，-负数=更稀疏）。 */
    public static int spawnDensityDeltaPct(int sky, boolean night) {
        int delta = switch (sky) {
            case 2 -> -5;   // 雪：密度 -5%
            case 5 -> -10;  // 暴雪：密度 -10%
            case 4 -> 8;    // 雷暴：+8%
            default -> 0;
        };
        if (night) {
            delta += 10;    // 深夜夜行激化：密度 +10%
        }
        return delta;
    }

    /** 2026-12-23 Phase 2：天气持续累积阶段（0=初起 1=深入 2=极盛）。 */
    public static int accumStage(int sky, int elapsedSec) {
        if (sky == 0 || sky == 6 || sky == 7) {
            return 0;
        }
        int mins = Math.max(0, elapsedSec / 60);
        if (mins >= 12) return 2;
        if (mins >= 5) return 1;
        return 0;
    }

    /**
     * 2026-12-23 Phase 2：通用状态标签位掩码：
     * bit0=潮湿 bit1=结冰 bit2=泥泞 bit3=昏暗 bit4=感电 bit5=严寒/酷热
     */
    public static int statusTagMask(int sky, boolean night, int accumStage, int tempTenths) {
        int mask = 0;
        switch (sky) {
            case 1 -> { // RAIN: 潮湿 -> 积水/泥泞
                mask |= 0x01;
                if (accumStage >= 1) mask |= 0x04;
            }
            case 4 -> { // STORM: 潮湿 + 泥泞 + 感电
                mask |= 0x01 | 0x04 | 0x10;
            }
            case 2, 5 -> { // SNOW / BLIZZARD: 结冰 + 严寒
                mask |= 0x02 | 0x20;
            }
            case 3 -> { // OVERCAST: 昏暗
                mask |= 0x08;
            }
            case 8 -> { // SANDSTORM: 昏暗 + 酷热
                mask |= 0x08;
                if (tempTenths >= 280) mask |= 0x20;
            }
            default -> {
                if (night) mask |= 0x08;
            }
        }
        if (tempTenths <= 20 || tempTenths >= 320) {
            mask |= 0x20;
        }
        return mask;
    }
}
