package org.gms.client;

import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.DamageSkinInventoryDataService;
import org.gms.util.DatabaseConnection;

import lombok.extern.slf4j.Slf4j;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 玩家拥有的伤害皮肤（DB 权威 xy_damageskin_inventory）。
 * 照 S10 同名类移植到 s9；DatabaseConnection 在 s9 为 org.gms.util.DatabaseConnection。
 */
@Slf4j
public final class DamageSkinInventory {
    public static final int DEFAULT_SKIN_ID = 0;
    private final Set<Integer> owned = new HashSet<>();
    private final Lock lock = new ReentrantLock();

    public boolean ownsSkin(int skinId) {
        if (skinId == DEFAULT_SKIN_ID) return true;
        lock.lock();
        try { return owned.contains(skinId); } finally { lock.unlock(); }
    }

    public Set<Integer> getOwnedIds() {
        lock.lock();
        try {
            TreeSet<Integer> snapshot = new TreeSet<>();
            snapshot.add(DEFAULT_SKIN_ID);
            snapshot.addAll(owned);
            return Collections.unmodifiableSet(snapshot);
        } finally { lock.unlock(); }
    }

    public boolean addSkin(int characterId, int skinId) {
        if (skinId == DEFAULT_SKIN_ID) return false;
        lock.lock();
        try { if (!owned.add(skinId)) return false; } finally { lock.unlock(); }
        try (var store = DamageSkinInventoryDataService.open()) {
            store.addSkinInsertXyDamageskinInventory(characterId, skinId);
            return true;
        } catch (Exception e) {
            lock.lock();
            try { owned.remove(skinId); } finally { lock.unlock(); }
            log.error("damage skin insert failed chr={} skin={}", characterId, skinId, e);
            return false;
        }
    }

    public void loadSkins(int characterId) {
        lock.lock();
        try {
            owned.clear();
            try (var store = DamageSkinInventoryDataService.open()) {
                {
                    for (StoreRow rs : store.loadSkinsSelectXyDamageskinInventory(characterId)) owned.add(rs.getInt("skinId"));
                }
            }
        } catch (Exception e) {
            log.error("load damage skins failed chr={}", characterId, e);
        } finally { lock.unlock(); }
    }
}
