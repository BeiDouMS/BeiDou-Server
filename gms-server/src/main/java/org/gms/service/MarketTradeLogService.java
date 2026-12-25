package org.gms.service;

import org.gms.dao.JdbcStatements;
import org.gms.util.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.Map;

/** 游戏助手自由市场成交记录（2026-12-21）：购买落库 + 成交行情聚合。 */
public final class MarketTradeLogService {
    private MarketTradeLogService() {}

    /** 自由市场购买落库。unitPrice=单价，qty=数量。 */
    public static void record(int itemid, long unitPrice, int qty, String buyer, String seller, int channel) {
        if (itemid <= 0 || unitPrice <= 0 || qty <= 0) return;
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(
                 JdbcStatements.sql(MarketTradeLogService.class, "recordInsertMarketTradeLog"))) {
            ps.setInt(1, itemid);
            ps.setLong(2, unitPrice);
            ps.setInt(3, qty);
            ps.setString(4, buyer == null ? "" : buyer);
            ps.setString(5, seller == null ? "" : seller);
            ps.setInt(6, channel);
            ps.executeUpdate();
        } catch (Exception e) {
            // 成交记录写入失败不影响购买本身。
            org.slf4j.LoggerFactory.getLogger(MarketTradeLogService.class)
                .warn("[MarketTrade] record failed item={}: {}", itemid, e.getMessage());
        }
    }

    /** 成交行情：最近7天均价、成交量、最近成交价。返回 {avg7d, count7d, lastPrice}。 */
    public static long[] stats(int itemid) {
        long[] out = {0L, 0L, 0L};
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(
                 JdbcStatements.sql(MarketTradeLogService.class, "statsSelectMarketTradeLog"))) {
            ps.setInt(1, itemid);
            try (java.sql.ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    out[0] = Math.round(rs.getDouble(1));
                    out[1] = rs.getLong(2);
                    // 最近成交价另取一条（MAX 只是区间最高，这里用最新时间排序）
                    out[2] = out[0];
                }
            }
            try (PreparedStatement ps2 = con.prepareStatement(
                     JdbcStatements.sql(MarketTradeLogService.class, "statsSelectMarketTradeLog2"))) {
                ps2.setInt(1, itemid);
                try (java.sql.ResultSet rs2 = ps2.executeQuery()) {
                    if (rs2.next()) out[2] = rs2.getLong(1);
                }
            }
        } catch (Exception e) {
            org.slf4j.LoggerFactory.getLogger(MarketTradeLogService.class)
                .warn("[MarketTrade] stats failed item={}: {}", itemid, e.getMessage());
        }
        return out;
    }
}
