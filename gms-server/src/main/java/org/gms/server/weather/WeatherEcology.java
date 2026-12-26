package org.gms.server.weather;

import org.gms.server.life.Monster;
import org.gms.server.maps.MapleMap;

/** 普通野外怪的两个独立时间参数。只缩放本次冷却和仇恨存续，不改变伤害、命中或目标排序。 */
public final class WeatherEcology {
    private WeatherEcology() {
    }

    private static boolean eligible(Monster mob, MapleMap map) {
        return map != null && !mob.isBoss() && !mob.getStats().isFriendly() && map.usesWeatherEcology();
    }

    /** 保留全服 RespawnTask 节拍、轮回和指定秒数的刷新。到期后由下一次任务实际补位。 */
    public static int respawnDelay(Monster mob, int mobTime, int delayMs) {
        if (mobTime != 0 || delayMs <= 0) {
            return delayMs;
        }
        MapleMap map = mob.getMap();
        if (!eligible(mob, map) || map.isReincarnActive()) {
            return delayMs;
        }
        int delta = WeatherClimate.spawnIntervalDeltaPct(WeatherService.skyForMap(map.getId()), WeatherService.isNight());
        return (int) Math.min(Integer.MAX_VALUE, Math.max(1L, Math.round(delayMs * (1.0 + delta / 100.0))));
    }

    /** 每次新命中重新取值，变化仅影响本条仇恨的后续消退。 */
    public static double attention(Monster mob) {
        MapleMap map = mob.getMap();
        return eligible(mob, map)
                ? WeatherBehaviorManager.aggroForSky(WeatherService.skyForMap(map.getId()), WeatherService.isNight())
                : 1.0;
    }
}
