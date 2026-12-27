/*
 * WitchForestHandler — 魔女森林抽奖（2026-11-24 完善：倒计时/奖池预览/全服广播）。
 * Wire: C->S 0x3719 [byte action: 0=OPEN,1=DRAW][byte drawType 0..3],
 *       S->C 0x371A snapshot, S->C 0x371F 全服获奖广播。
 */
package org.gms.net.server.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.dao.entity.WitchRewardDO;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.PacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.server.CashShop;
import org.gms.server.witch.WitchConfigManager;
import org.gms.util.PacketCreator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

public final class WitchForestHandler implements PacketHandler {
    private static final Logger log = LoggerFactory.getLogger(WitchForestHandler.class);
    private static final int REQ_OPEN = 0, REQ_DRAW = 1;
    private static final Map<Integer, Integer> DRAW_COUNTS = new ConcurrentHashMap<>();

    @Override
    public void handlePacket(InPacket p, Client c) {
        WitchConfigManager.ensureLoaded();
        final Character player = c.getPlayer();
        if (player == null || p.available() <= 0) return;
        final int action = p.readByte();

        if (action == REQ_DRAW) {
            if (p.available() < 1) return;
            final int drawType = p.readByte();
            if (drawType < 0 || drawType > 3) return;
            final boolean highPool = drawType >= 2;
            CashShop cs = player.getCashShop();
            int costEach;
            int times;
            List<WitchRewardDO> batch = new ArrayList<>();
            // 配置 reload 同步在此类上，选择奖池和计算价格必须使用同一版数据。
            synchronized (WitchConfigManager.class) {
                times = (drawType & 1) == 1 ? WitchConfigManager.tenDrawCount() : 1;
                costEach = WitchConfigManager.cost(highPool);
                // 兼容仅带 drawType 的旧端。新版带确认页的单价、数量，改价后必须重新确认。
                int tail = p.available();
                boolean quote = tail == 0 || (tail == 8 && p.readInt() == costEach && p.readInt() == times);
                if (quote && !WitchConfigManager.isExpired() && validPrice(costEach, times)) {
                    for (int i = 0; i < times; ++i) {
                        WitchRewardDO e = WitchConfigManager.draw(highPool);
                        if (e == null || e.getItemId() == null || e.getItemId() <= 0 || e.getQty() == null
                                || e.getQty() < 1 || e.getQty() > Short.MAX_VALUE
                                || (ItemConstants.isEquipment(e.getItemId()) && e.getQty() != 1)) break;
                        batch.add(e);
                    }
                }
            }
            if (batch.isEmpty() || batch.size() != times || !player.isAlive() || player.getTrade() != null
                    || player.isChangingMaps() || !player.isLoggedInWorld()) {
                reject(c, cs, drawType);
                return;
            }
            List<Integer> ids = new ArrayList<>(), qtys = new ArrayList<>(), grades = new ArrayList<>();
            int total = costEach * times;
            boolean reserved;
            synchronized (cs) {
                reserved = cs.getCash(CashShop.NX_CREDIT) >= total;
                if (reserved) cs.gainCash(CashShop.NX_CREDIT, -total);
            }
            if (!reserved) {
                reject(c, cs, drawType);
                return;
            }
            boolean special = false;
            try {
                for (WitchRewardDO e : batch) {
                    int itemId = e.getItemId();
                    var inv = player.getInventory(ItemConstants.getInventoryType(itemId));
                    if (inv == null || c.getPlayer() != player) break;
                    inv.lockInventory();
                    try {
                        // 在同一可重入背包锁内检查完整数量，避免堆叠一半后才报告没有空格。
                        if (!InventoryManipulator.addDefaultGrant(c, itemId, e.getQty().shortValue())) break;
                        ids.add(itemId);
                        qtys.add(e.getQty());
                        int grade = e.getGrade() == null ? 0 : e.getGrade();
                        grades.add(grade);
                        if (grade >= 4) special = true;
                    } finally {
                        inv.unlockInventory();
                    }
                }
            } catch (RuntimeException ex) {
                log.error("[WitchForest] delivery interrupted after {} rewards", ids.size(), ex);
            } finally {
                int refund = (times - ids.size()) * costEach;
                if (refund != 0) cs.gainCash(CashShop.NX_CREDIT, refund);
            }
            for (int i = 0; i < ids.size(); i++) {
                if (grades.get(i) < 1) continue;
                try {
                    player.getWorldServer().broadcastPacket(
                            PacketCreator.witchForestBroadcast(player.getName(), ids.get(i), grades.get(i), highPool));
                } catch (Exception ex) {
                    log.warn("[WitchForest] broadcast failed", ex);
                }
            }
            int draws = getDraws(player) + ids.size();
            setDraws(player, draws);
            c.sendPacket(PacketCreator.witchForestResult(drawType, ids, qtys, grades,
                    cs.getCash(CashShop.NX_CREDIT), special));
            log.info("[WitchForest] {} drew type={} times={} got={} nxLeft={} special={}",
                    player.getName(), drawType, ids.size(), ids, cs.getCash(CashShop.NX_CREDIT), special);
            return;
        }

        sendState(c, player);
    }

    private static void sendState(Client c, Character player) {
        org.gms.net.packet.Packet snapshot;
        synchronized (WitchConfigManager.class) {
            var pv = WitchConfigManager.preview();
            snapshot = PacketCreator.witchForestState(
                    player.getCashShop().getCash(CashShop.NX_CREDIT), getDraws(player),
                    WitchConfigManager.secondsUntilEnd(), WitchConfigManager.miracleNow(),
                    pv.itemIds, pv.grades, pv.normalCount, pv.grades.size() - pv.normalCount);
        }
        c.sendPacket(snapshot);
    }

    static boolean validPrice(int cost, int times) {
        return cost >= 0 && times > 0 && times <= 255 && (long) cost * times <= Integer.MAX_VALUE;
    }

    private static void reject(Client c, CashShop cs, int drawType) {
        c.sendPacket(PacketCreator.witchForestResult(drawType, List.of(), List.of(), List.of(),
                cs.getCash(CashShop.NX_CREDIT), false));
    }

    private static int getDraws(Character player) {
        return DRAW_COUNTS.getOrDefault(player.getId(), 0);
    }

    private static void setDraws(Character player, int value) {
        DRAW_COUNTS.put(player.getId(), value);
    }

    @Override
    public boolean validateState(Client c) {
        return true;
    }
}
