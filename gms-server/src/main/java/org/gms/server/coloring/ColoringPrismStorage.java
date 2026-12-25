/*
 * ColoringPrismStorage - Coloring Prism persistence (0x11D/0x184, full target space).
 *
 * Aligned with coloring-prism2: 18 tint columns from V1.11.72 plus skilltints
 * from V1.11.81. tintKey space: itemId, itemId+10M, 1/2/3 (hair/face/skin),
 * 5010000..5019999 (cash effect), skillId+30M.
 * Memory mirror indexed by (characterId, tintKey); SQL best-effort with
 * throttled WARN and automatic recovery.
 */
package org.gms.server.coloring;

import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.ColoringPrismStorageDataService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class ColoringPrismStorage {
    private static final Logger log = LoggerFactory.getLogger(ColoringPrismStorage.class);
    private static final ColoringPrismStorage INSTANCE = new ColoringPrismStorage();

    private final Map<Integer, Map<Integer, ColoringPrismDye>> byChar = new ConcurrentHashMap<>();
    private volatile boolean tableUsable = true;
    private volatile long lastWarnMs = 0L;
    private static final long WARN_INTERVAL_MS = 60_000L;

    private ColoringPrismStorage() {}

    public static ColoringPrismStorage get() {
        return INSTANCE;
    }

    public List<ColoringPrismDye> loadByCharacter(int charId) {
        Map<Integer, ColoringPrismDye> cached = byChar.get(charId);
        if (cached == null) {
            Map<Integer, ColoringPrismDye> loaded = loadFromDb(charId);
            cached = byChar.computeIfAbsent(charId, k -> new ConcurrentHashMap<>());
            cached.putAll(loaded);
        }
        return visible(cached);
    }

    /** 写入/覆盖一条染色（内存立即生效，DB best-effort）。identity 视为清除。 */
    public void upsert(ColoringPrismDye dye) {
        if (dye.isIdentity()) {
            delete(dye.characterId(), dye.tintKey());
            return;
        }
        byChar.computeIfAbsent(dye.characterId(), k -> new ConcurrentHashMap<>())
               .put(dye.tintKey(), dye);
        if (!readyForDb("upsert")) return;
        try (var store = ColoringPrismStorageDataService.open()) {
            if (isLook(dye.tintKey())) {
                String col = lookPrefix(dye.tintKey());
                store.upsertUpdateCharacters(col, dye.hue(), dye.chroma(), dye.bright(), dye.characterId());
            } else if (isSkill(dye.tintKey())) {
                store.upsertInsertSkilltints(dye.characterId(), dye.tintKey() - 30000000, dye.hue(), dye.chroma(), dye.bright());
            } else if (isEffect(dye.tintKey())) {
                int itemId = dye.tintKey() - 10000000;
                store.upsertUpdateInventoryequipment(dye.hue(), dye.chroma(), dye.bright(), dye.characterId(), itemId);
            } else if (isCashEffect(dye.tintKey())) {
                store.upsertUpdateInventoryitems(dye.hue(), dye.chroma(), dye.bright(), dye.characterId(), dye.tintKey());
            } else {
                store.upsertUpdateInventoryequipment2(dye.hue(), dye.chroma(), dye.bright(), dye.characterId(), dye.tintKey());
            }
        } catch (SQLException e) {
            markDbDown("upsert", e);
        }
    }

    /** 清除某个 tintKey。 */
    public void delete(int charId, int tintKey) {
        Map<Integer, ColoringPrismDye> m = byChar.get(charId);
        if (m != null) m.remove(tintKey);
        if (!readyForDb("delete")) return;
        try (var store = ColoringPrismStorageDataService.open()) {
            if (isLook(tintKey)) {
                String col = lookPrefix(tintKey);
                store.deleteUpdateCharacters(col, charId);
            } else if (isSkill(tintKey)) {
                store.deleteDeleteSkilltints(charId, tintKey - 30000000);
            } else if (isEffect(tintKey)) {
                int itemId = tintKey - 10000000;
                store.deleteUpdateInventoryequipment(charId, itemId);
            } else if (isCashEffect(tintKey)) {
                store.deleteUpdateInventoryitems(charId, tintKey);
            } else {
                store.deleteUpdateInventoryequipment2(charId, tintKey);
            }
        } catch (SQLException e) {
            markDbDown("delete", e);
        }
    }

    /** 角色下线只清内存镜像（SQL 已落盘，下次登录读回）。 */
    public void clearCache(int charId) {
        byChar.remove(charId);
    }

    private Map<Integer, ColoringPrismDye> loadFromDb(int charId) {
        Map<Integer, ColoringPrismDye> out = new ConcurrentHashMap<>();
        if (!readyForDb("loadFromDb")) return out;
        try (var store = ColoringPrismStorageDataService.open()) {
            // 角色自身 发/眼/肤
            {
                {
                    StoreRow rs = StoreRow.first(store.loadFromDbSelectCharacters(charId));
                    if (rs != null) {
                        add(out, new ColoringPrismDye(charId, 1,
                                rs.getInt("hairtinthue"), rs.getInt("hairtintchroma"), rs.getInt("hairtintbright")));
                        add(out, new ColoringPrismDye(charId, 2,
                                rs.getInt("facetinthue"), rs.getInt("facetintchroma"), rs.getInt("facetintbright")));
                        add(out, new ColoringPrismDye(charId, 3,
                                rs.getInt("skintinthue"), rs.getInt("skintintchroma"), rs.getInt("skintintbright")));
                    }
                }
            }
            // 已穿戴 + 背包装备本体与特效图层
            {
                {
                    for (StoreRow rs : store.loadFromDbSelectInventoryitems(charId)) {
                        int itemId = rs.getInt("itemid");
                        add(out, new ColoringPrismDye(charId, itemId,
                                rs.getInt("tinthue"), rs.getInt("tintchroma"), rs.getInt("tintbright")));
                        add(out, new ColoringPrismDye(charId, itemId + 10000000,
                                rs.getInt("tintfxhue"), rs.getInt("tintfxchroma"), rs.getInt("tintfxbright")));
                    }
                }
            }
            // 现金特效道具
            {
                {
                    for (StoreRow rs : store.loadFromDbSelectInventoryitems2(charId)) {
                        add(out, new ColoringPrismDye(charId, rs.getInt("itemid"),
                                rs.getInt("efftinthue"), rs.getInt("efftintchroma"), rs.getInt("efftintbright")));
                    }
                }
            }
            // 技能
            {
                {
                    for (StoreRow rs : store.loadFromDbSelectSkilltints(charId)) {
                        add(out, new ColoringPrismDye(charId, rs.getInt("skillid") + 30000000,
                                rs.getInt("tinthue"), rs.getInt("tintchroma"), rs.getInt("tintbright")));
                    }
                }
            }
        } catch (SQLException e) {
            markDbDown("loadFromDb", e);
        }
        return out;
    }

    private static void add(Map<Integer, ColoringPrismDye> out, ColoringPrismDye d) {
        if (!d.isIdentity()) out.put(d.tintKey(), d);
    }

    public static boolean isLook(int key) { return key >= 1 && key <= 3; }
    public static boolean isEffect(int key) { return key >= 10000000 && key <= 11999999; }
    public static boolean isCashEffect(int key) { return key >= 5010000 && key <= 5019999; }
    public static boolean isSkill(int key) { return key >= 30000000 && key <= 39999999; }

    private static String lookPrefix(int key) {
        return key == 1 ? "hairtint" : (key == 2 ? "facetint" : "skintint");
    }

    private boolean readyForDb(String op) {
        if (tableUsable) return true;
        try (var store = ColoringPrismStorageDataService.open()) {
            store.readyForDbSelectSkilltints();
            tableUsable = true;
            log.info("[ColorPrism] DB recovered, resuming persistence (op={})", op);
            return true;
        } catch (SQLException e) {
            warnThrottled(op, e);
            return false;
        }
    }

    private void markDbDown(String op, SQLException e) {
        tableUsable = false;
        warnThrottled(op, e);
    }

    private void warnThrottled(String op, SQLException e) {
        long now = System.currentTimeMillis();
        if (now - lastWarnMs >= WARN_INTERVAL_MS) {
            lastWarnMs = now;
            log.warn("[ColorPrism] DB unavailable, memory-only degradation (op={}): {}", op, e.getMessage());
        }
    }

    private static List<ColoringPrismDye> visible(Map<Integer, ColoringPrismDye> m) {
        List<ColoringPrismDye> out = new ArrayList<>();
        for (ColoringPrismDye d : m.values())
            if (!d.isIdentity()) out.add(d);
        return Collections.unmodifiableList(out);
    }
}
