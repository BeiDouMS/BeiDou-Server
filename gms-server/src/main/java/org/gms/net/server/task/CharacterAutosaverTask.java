/*
    This file is part of the HeavenMS MapleStory Server
    Copyleft (L) 2016 - 2019 RonanLana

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
*/
package org.gms.net.server.task;

import lombok.extern.slf4j.Slf4j;
import org.gms.client.Character;
import org.gms.config.GameConfig;
import org.gms.constants.game.GameConstants;
import org.gms.manager.ServerManager;
import org.gms.net.server.PlayerStorage;
import org.gms.net.server.Server;
import org.gms.net.server.world.World;
import org.gms.service.HpMpAlertService;
import org.gms.util.Pair;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * @author Ronan
 */
@Slf4j
public class CharacterAutosaverTask extends BaseTask implements Runnable {  // thanks Alex09 (Alex-0000) for noticing these runnable classes are tasks, "workers" runs them

    // World 各自注册一个任务。不同世界同一时刻触发时，不能相互跳过整轮角色存档。
    private final AtomicBoolean running = new AtomicBoolean();
    private static final Object SHARED_STATE_LOCK = new Object();
    private final Runnable saveSharedState;

    @Override
    public void run() {
        if (!GameConfig.getServerBoolean("use_autosave")) {
            return;
        }

        if (!running.compareAndSet(false, true)) {
            log.warn("CharacterAutosaverTask skipped: previous round still running");
            return;
        }

        long startMs = System.currentTimeMillis();
        int onlineCount = 0;
        int savedCount = 0;
        try {
            PlayerStorage ps = wserv.getPlayerStorage();
            Collection<Character> all = ps.getAllCharacters();
            for (Character chr : all) {
                if (chr == null) {
                    continue;
                }
                onlineCount++;
                if (chr.isLoggedIn()) {
                    // 轮回碑石：周期检查装备/消耗品到期回收（无权限但仍有技能时立即清），
                    // 补"到期后不下线仍能用"的缺口；正常状态零发包。
                    org.gms.reincarnation.ReincarnationSupport.refresh(chr);
                    chr.saveCharToDB(false);
                    savedCount++;
                }
            }
            // 警戒线缓存与定时提醒由全部世界共享，仅串行这段收尾，不阻塞其他世界存角色。
            synchronized (SHARED_STATE_LOCK) {
                saveSharedState.run();
            }
        } finally {
            running.set(false);
            long cost = System.currentTimeMillis() - startMs;
            log.info("CharacterAutosaverTask done: world={}, online={}, saved={}, cost={}ms",
                    wserv.getId(), onlineCount, savedCount, cost);
        }
    }

    private static void saveSharedState() {
        HpMpAlertService hpMpAlertService = ServerManager.getApplicationContext().getBean(HpMpAlertService.class);
        hpMpAlertService.saveAll();
        if (Server.getInstance().isNextTime()) {
            Pair<byte[], byte[]> pair = GameConstants.getEnc();
            log.warn(new String(pair.getLeft(), StandardCharsets.UTF_8));
            log.warn(new String(pair.getRight(), StandardCharsets.UTF_8));
        }
    }

    public CharacterAutosaverTask(World world) {
        this(world, CharacterAutosaverTask::saveSharedState);
    }

    CharacterAutosaverTask(World world, Runnable saveSharedState) {
        super(world);
        this.saveSharedState = saveSharedState;
    }
}
