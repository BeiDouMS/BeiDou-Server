package org.gms.service;

import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.MarketTradeLogDataService;

import java.util.Map;

/** 游戏助手自由市场成交记录（2026-12-21）：购买落库 + 成交行情聚合。 */
public final class MarketTradeLogService {
    private MarketTradeLogService() {}

    /** 自由市场购买落库。unitPrice=单价，qty=数量。 */
    public static void record(int itemid, long unitPrice, int qty, String buyer, String seller, int channel) {
        if (itemid <= 0 || unitPrice <= 0 || qty <= 0) return;
        try (var store = MarketTradeLogDataService.open()) {
            store.recordInsertMarketTradeLog(itemid, unitPrice, qty, buyer == null ? "" : buyer, seller == null ? "" : seller, channel);
        } catch (Exception e) {
            // 成交记录写入失败不影响购买本身。
            org.slf4j.LoggerFactory.getLogger(MarketTradeLogService.class)
                .warn("[MarketTrade] record failed item={}: {}", itemid, e.getMessage());
        }
    }

    /** 成交行情：最近7天均价、成交量、最近成交价。返回 {avg7d, count7d, lastPrice}。 */
    public static long[] stats(int itemid) {
        long[] out = {0L, 0L, 0L};
        try (var store = MarketTradeLogDataService.open()) {
            {
                StoreRow rs = StoreRow.first(store.statsSelectMarketTradeLog(itemid));
                if (rs != null) {
                    out[0] = Math.round(rs.getDouble(1));
                    out[1] = rs.getLong(2);
                    // 最近成交价另取一条（MAX 只是区间最高，这里用最新时间排序）
                    out[2] = out[0];
                }
            }
            {
                {
                    StoreRow rs2 = StoreRow.first(store.statsSelectMarketTradeLog2(itemid));
                    if (rs2 != null) out[2] = rs2.getLong(1);
                }
            }
        } catch (Exception e) {
            org.slf4j.LoggerFactory.getLogger(MarketTradeLogService.class)
                .warn("[MarketTrade] stats failed item={}: {}", itemid, e.getMessage());
        }
        return out;
    }
}
