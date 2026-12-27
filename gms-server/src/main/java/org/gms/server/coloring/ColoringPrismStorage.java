/*
 * ColoringPrismStorage - Coloring Prism persistence (0x11D/0x184, full 11-tab target space).
 *
 * Persistence targets:
 *   - characters (V1.11.72): 1=hair, 2=face, 3=skin
 *   - inventoryequipment (V1.11.72): itemId (equip body), itemId+10M (equip effect)
 *   - inventoryitems (V1.11.72): 5010000..5019999 (cash effect)
 *   - skilltints (V1.11.81): skillId+30M (skill)
 *   - character_extra_tints (V1.11.84): 4=weaponFX, 301xxxx=chair, 500xxxx=pet,
 *       40000000+skinId=damageSkin, plus fallback for un-persisted equip/mount rows.
 */
package org.gms.server.coloring;

import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.ColoringPrismStorageDataService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class ColoringPrismStorage {
    private static final Logger log = LoggerFactory.getLogger(ColoringPrismStorage.class);
    private static final ColoringPrismStorage INSTANCE = new ColoringPrismStorage();

    public static final int KEY_HAIR = 1;
    public static final int KEY_FACE = 2;
    public static final int KEY_SKIN = 3;
    public static final int KEY_WEAPON_FX = 4;
    public static final int EFFECT_BIAS = 10_000_000;
    public static final int SKILL_BIAS = 30_000_000;
    public static final int DAMAGE_SKIN_BIAS = 40_000_000;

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

    /** 写入/覆盖一条染色（内存立即生效，DB 同步落盘）。identity 视为清除。 */
    public void upsert(ColoringPrismDye dye) {
        if (dye.isIdentity()) {
            delete(dye.characterId(), dye.tintKey());
            return;
        }
        byChar.computeIfAbsent(dye.characterId(), k -> new ConcurrentHashMap<>())
                .put(dye.tintKey(), dye);
        if (!readyForDb("upsert")) return;
        try (var store = ColoringPrismStorageDataService.open()) {
            int key = dye.tintKey();
            if (isLook(key)) {
                String col = lookPrefix(key);
                store.upsertUpdateCharacters(col, dye.hue(), dye.chroma(), dye.bright(), dye.characterId());
            } else if (isSkill(key)) {
                store.upsertInsertSkilltints(dye.characterId(), key - SKILL_BIAS, dye.hue(), dye.chroma(), dye.bright());
            } else if (isExtra(key)) {
                upsertExtra(store.connection(), dye);
            } else if (isEffect(key)) {
                int itemId = key - EFFECT_BIAS;
                int rows = store.upsertUpdateInventoryequipment(dye.hue(), dye.chroma(), dye.bright(), dye.characterId(), itemId);
                if (rows == 0) upsertExtra(store.connection(), dye);
            } else if (isCashEffect(key)) {
                int rows = store.upsertUpdateInventoryitems(dye.hue(), dye.chroma(), dye.bright(), dye.characterId(), key);
                if (rows == 0) upsertExtra(store.connection(), dye);
            } else {
                int rows = store.upsertUpdateInventoryequipment2(dye.hue(), dye.chroma(), dye.bright(), dye.characterId(), key);
                if (rows == 0) upsertExtra(store.connection(), dye);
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
                store.deleteDeleteSkilltints(charId, tintKey - SKILL_BIAS);
            } else if (isExtra(tintKey)) {
                store.deleteDeleteCharacterExtraTints(charId, tintKey);
            } else if (isEffect(tintKey)) {
                int itemId = tintKey - EFFECT_BIAS;
                store.deleteUpdateInventoryequipment(charId, itemId);
                store.deleteDeleteCharacterExtraTints(charId, tintKey);
            } else if (isCashEffect(tintKey)) {
                store.deleteUpdateInventoryitems(charId, tintKey);
                store.deleteDeleteCharacterExtraTints(charId, tintKey);
            } else {
                store.deleteUpdateInventoryequipment2(charId, tintKey);
                store.deleteDeleteCharacterExtraTints(charId, tintKey);
            }
        } catch (SQLException e) {
            markDbDown("delete", e);
        }
    }

    /** 角色下线只清内存镜像（SQL 已落盘，下次登录读回）。 */
    public void clearCache(int charId) {
        byChar.remove(charId);
    }

    private static void upsertExtra(Connection con, ColoringPrismDye dye) throws SQLException {
        ColoringPrismStorageDataService.using(con).upsertExtraInsertCharacterExtraTints(dye.characterId(), dye.tintKey(), dye.hue(), dye.chroma(), dye.bright());
    }

    private Map<Integer, ColoringPrismDye> loadFromDb(int charId) {
        Map<Integer, ColoringPrismDye> out = new ConcurrentHashMap<>();
        if (!readyForDb("loadFromDb")) return out;
        try (var store = ColoringPrismStorageDataService.open()) {
            // 1. 角色自身 发/眼/肤
            {
                {
                    StoreRow rs = StoreRow.first(store.loadFromDbSelectCharacters(charId));
                    if (rs != null) {
                        add(out, new ColoringPrismDye(charId, KEY_HAIR,
                                rs.getInt("hairtinthue"), rs.getInt("hairtintchroma"), rs.getInt("hairtintbright")));
                        add(out, new ColoringPrismDye(charId, KEY_FACE,
                                rs.getInt("facetinthue"), rs.getInt("facetintchroma"), rs.getInt("facetintbright")));
                        add(out, new ColoringPrismDye(charId, KEY_SKIN,
                                rs.getInt("skintinthue"), rs.getInt("skintintchroma"), rs.getInt("skintintbright")));
                    }
                }
            }
            // 2. 已穿戴 + 背包装备本体与特效图层
            {
                {
                    for (StoreRow rs : store.loadFromDbSelectInventoryitems(charId)) {
                        int itemId = rs.getInt("itemid");
                        add(out, new ColoringPrismDye(charId, itemId,
                                rs.getInt("tinthue"), rs.getInt("tintchroma"), rs.getInt("tintbright")));
                        add(out, new ColoringPrismDye(charId, itemId + EFFECT_BIAS,
                                rs.getInt("tintfxhue"), rs.getInt("tintfxchroma"), rs.getInt("tintfxbright")));
                    }
                }
            }
            // 3. 现金特效道具
            {
                {
                    for (StoreRow rs : store.loadFromDbSelectInventoryitems2(charId)) {
                        add(out, new ColoringPrismDye(charId, rs.getInt("itemid"),
                                rs.getInt("efftinthue"), rs.getInt("efftintchroma"), rs.getInt("efftintbright")));
                    }
                }
            }
            // 4. 技能
            {
                {
                    for (StoreRow rs : store.loadFromDbSelectSkilltints(charId)) {
                        add(out, new ColoringPrismDye(charId, rs.getInt("skillid") + SKILL_BIAS,
                                rs.getInt("tinthue"), rs.getInt("tintchroma"), rs.getInt("tintbright")));
                    }
                }
            }
            // 5. 扩展染色表（刀光/宠物/坐骑/伤害皮肤/椅子等）
            {
                {
                    for (StoreRow rs : store.loadFromDbSelectCharacterExtraTints(charId)) {
                        add(out, new ColoringPrismDye(charId, rs.getInt("tint_key"),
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

    public static boolean isLook(int key) { return key >= KEY_HAIR && key <= KEY_SKIN; }
    public static boolean isWeaponFx(int key) { return key == KEY_WEAPON_FX; }
    public static boolean isChair(int key) { return key >= 3_010_000 && key <= 3_019_999; }
    public static boolean isPet(int key) { return key >= 5_000_000 && key <= 5_009_999; }
    public static boolean isCashEffect(int key) { return key >= 5_010_000 && key <= 5_019_999; }
    public static boolean isEffect(int key) { return key >= 10_000_000 && key <= 11_999_999; }
    public static boolean isSkill(int key) { return key >= 30_000_000 && key <= 39_999_999; }
    public static boolean isDamageSkin(int key) { return key >= 40_000_000 && key <= 49_999_999; }
    public static boolean isExtra(int key) {
        return isWeaponFx(key) || isChair(key) || isPet(key) || isDamageSkin(key);
    }

    private static String lookPrefix(int key) {
        return key == KEY_HAIR ? "hairtint" : (key == KEY_FACE ? "facetint" : "skintint");
    }

    private boolean readyForDb(String op) {
        if (tableUsable) return true;
        try (var store = ColoringPrismStorageDataService.open()) {
            store.readyForDbSelectCharacterExtraTints();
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
