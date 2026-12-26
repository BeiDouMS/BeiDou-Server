/*
    This file is part of a Maple Story Server and is redistributed under the
    licence below
    s9: WeatherPackets.broadcast 同步暴雪步速并按实际在场地图刷新夜行遭遇。
*/
package org.gms.net.server.task;

import org.gms.net.server.world.World;
import org.gms.server.weather.WeatherPackets;
import org.gms.server.weather.WeatherService;

/**
 * Keeps every client in the world looking at the same sky.
 *
 * <p>Two jobs: re-roll weather when due, and re-broadcast so client clocks cannot drift.
 * The day/night phase needs no ticking (pure function of wall time). Runs on the shared
 * TimerManager pool. Per-player sends are guarded and encounters use per-map state.
 */
public class WeatherTask extends BaseTask implements Runnable {

    /**
     * Broadcast period. Also the granularity at which a due weather roll is noticed.
     * s9 timing config (2026-11-18, V1.9.10): no longer a hard constant — reads
     * WeatherService.broadcastIntervalMs(), which the DB snapshot populates.
     * Reschedule semantics: World only reads this once at startup when registering
     * the timer, so a web change to broadcast_interval_seconds takes effect on the
     * NEXT server restart (running timers are deliberately not rescheduled here).
     */
    public static long intervalMs() {
        return WeatherService.broadcastIntervalMs();
    }

    public WeatherTask(World world) {
        super(world);
    }

    @Override
    public void run() {
        if (wserv == null || wserv.getPlayerStorage() == null) {
            return;
        }
        boolean changed = WeatherService.rollIfDue();
        WeatherPackets.broadcast(wserv, false);
        if (changed) {
            log.debug("World {} weather -> {}", wserv.getId(),
                    WeatherService.skyName(WeatherService.currentSky()));
        }
    }

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(WeatherTask.class);
}
