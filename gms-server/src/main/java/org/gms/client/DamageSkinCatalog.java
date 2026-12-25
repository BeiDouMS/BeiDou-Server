package org.gms.client;

import org.gms.dao.JdbcStatements;
import lombok.extern.slf4j.Slf4j;
import org.gms.util.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

/**
 * 伤害皮肤目录（xy_damageskin_catalog，价格 DB 权威）。
 * s9 版不依赖服务端 WZ provider：皮肤字形资源在客户端，目录由 SQL 种子维护。
 */
@Slf4j
public final class DamageSkinCatalog {
    private static final TreeMap<Integer, Long> prices = new TreeMap<>();
    private static boolean loaded = false;

    private DamageSkinCatalog() {}

    public static synchronized void loadOrSeed() {
        if (loaded) return;
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(
                     JdbcStatements.sql(DamageSkinCatalog.class, "loadOrSeedSelectXyDamageskinCatalog"));
             ResultSet rs = ps.executeQuery()) {
            prices.clear();
            while (rs.next()) {
                int id = rs.getInt("skinId");
                if (id > 0) prices.put(id, rs.getLong("priceMesos"));
            }
            loaded = true;
            log.info("DamageSkinCatalog: loaded {} skins", prices.size());
        } catch (Exception e) {
            log.error("DamageSkinCatalog load failed (table may not exist yet)", e);
        }
    }

    public static long getPrice(int skinId) {
        if (skinId == DamageSkinInventory.DEFAULT_SKIN_ID) return -1L;
        Long p = prices.get(skinId);
        return p == null ? -1L : p;
    }

    public static boolean contains(int skinId) {
        return skinId != DamageSkinInventory.DEFAULT_SKIN_ID && prices.containsKey(skinId);
    }

    public static Map<Integer, Long> getAll() {
        loadOrSeed();
        return Collections.unmodifiableMap(prices);
    }
}
