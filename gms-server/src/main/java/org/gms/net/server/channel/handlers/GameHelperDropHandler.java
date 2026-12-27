package org.gms.net.server.channel.handlers;

import com.mybatisflex.core.query.QueryWrapper;
import lombok.AllArgsConstructor;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.dao.entity.DropDataDO;
import org.gms.dao.mapper.DropDataMapper;
import org.gms.manager.ServerManager;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.OutPacket;
import org.gms.service.MobMapCountService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;

/**
 * 游戏助手「怪物金币掉落信息」C→S handler（2026-12-20）。
 *
 * wire：C→S GAME_HELPER_DROP 0x37A5 = int mobId
 *       S→C GAME_HELPER_DROP_INFO 0x37A5 =
 *         int mobId + int minQty + int maxQty + int chance(万分比) + float dropRate + float mesoRate
 *
 * 数据源：drop_data 表 itemid=0 的金币掉落行（minimum_quantity/maximum_quantity/chance），
 *         服务器默认爆率取 world.getDropRate()/getMesoRate()（game_config 的 drop_rate/meso_rate）。
 */
@AllArgsConstructor
public final class GameHelperDropHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(GameHelperDropHandler.class);

    private final DropDataMapper dropDataMapper;

    public GameHelperDropHandler() {
        this(ServerManager.getApplicationContext().getBean(DropDataMapper.class));
    }

    @Override
    public void handlePacket(InPacket p, Client c) {
        Character self = c.getPlayer();
        if (self == null) return;
        int mobId = p.readInt();
        // 冷启动先返回掉落明细，索引就绪时只为当前选择补发含刷点数量的完整包。
        boolean refresh = !MobMapCountService.ready();
        send(c, mobId);
        if (refresh) MobMapCountService.whenReady(c, MobMapCountService.Request.DROP, mobId, this::send);
    }

    private void send(Client c, int mobId) {
        int minQty = 0, maxQty = 0, chance = 0;
        try {
            DropDataDO probe = new DropDataDO();
            probe.setDropperid(mobId);
            probe.setItemid(0);   // itemid=0 = 金币掉落
            QueryWrapper qw = QueryWrapper.create(probe);
            List<DropDataDO> rows = dropDataMapper.selectListByQuery(qw);
            if (rows != null && !rows.isEmpty()) {
                DropDataDO row = rows.get(0);
                minQty = row.getMinimumQuantity() == null ? 0 : row.getMinimumQuantity();
                maxQty = row.getMaximumQuantity() == null ? 0 : row.getMaximumQuantity();
                chance = row.getChance() == null ? 0 : row.getChance();
            }
        } catch (Exception e) {
            log.warn("[GameHelperDrop] query drop_data failed mobId={}: {}", mobId, e.getMessage());
        }

        float dropRate = c.getWorldServer() == null ? 1.0f : c.getWorldServer().getDropRate();
        float mesoRate = c.getWorldServer() == null ? 1.0f : c.getWorldServer().getMesoRate();

        OutPacket out = OutPacket.create(SendOpcode.GAME_HELPER_DROP_INFO);
        out.writeInt(mobId);
        out.writeInt(minQty);
        out.writeInt(maxQty);
        out.writeInt(chance);                                  // 万分比，客户端 /10000 显示百分比
        out.writeInt(Math.round(dropRate * 100));              // 倍率×100：1.0→100, 100.0→10000
        out.writeInt(Math.round(mesoRate * 100));
        // 追加：出没地区各地图刷怪数量（客户端据此显示 ×N）。
        Map<Integer, Integer> mapCounts = org.gms.service.MobMapCountService.countsFor(mobId);
        int remainingMaps = Math.min(300, mapCounts.size());
        out.writeShort((short) remainingMaps);
        for (Map.Entry<Integer, Integer> en : mapCounts.entrySet()) {
            if (remainingMaps-- == 0) break;
            out.writeInt(en.getKey());
            out.writeInt(en.getValue());
        }
        c.sendPacket(out);
    }
}
