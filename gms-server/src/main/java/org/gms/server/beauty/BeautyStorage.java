package org.gms.server.beauty;

import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.BeautyStorageDataService;

import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;

/** 美容院造型槽存储（DB 权威，照 v83 语义移植到 s9）。 */
@Slf4j
public final class BeautyStorage {
    private BeautyStorage() {}

    public static List<BeautyData> loadAll(int characterId) {
        List<BeautyData> out = new ArrayList<>();
        try (var store = BeautyStorageDataService.open()) {
            {
                for (StoreRow rs : store.loadAllSelectBeautystorage(characterId)) out.add(fromRow(rs));
            }
        } catch (Exception e) {
            log.error("load beauty slots failed chr={}", characterId, e);
        }
        return out;
    }

    public static void save(BeautyData d) {
        try (var store = BeautyStorageDataService.open()) {
            store.saveInsertBeautystorage(d.characterId(), d.slot(), d.type(), d.gender(), d.skin(), d.hair(), d.face(), d.hat(), d.top(), d.bottom(), d.shoes(), d.weapon(), d.cashWeapon());
        } catch (Exception e) {
            log.error("save beauty slot failed chr={} slot={} type={}", d.characterId(), d.slot(), d.type(), e);
        }
    }

    public static void delete(int characterId, int slot, int type) {
        try (var store = BeautyStorageDataService.open()) {
            store.deleteDeleteBeautystorage(characterId, slot, type);
        } catch (Exception e) {
            log.error("delete beauty slot failed chr={}", characterId, e);
        }
    }

    public static int getUnlockedSlots(int characterId) {
        try (var store = BeautyStorageDataService.open()) {
            {
                StoreRow rs = StoreRow.first(store.getUnlockedSlotsSelectBeautyunlock(characterId));
                if (rs != null) return rs.getInt("slots");
            }
        } catch (Exception e) {
            log.error("get beauty unlock failed chr={}", characterId, e);
        }
        return 0;
    }

    public static void setUnlockedSlots(int characterId, int slots) {
        try (var store = BeautyStorageDataService.open()) {
            // 容量取服务端配置（默认60/硬上限60），配置从大改小时自动夹到新上限，不越界。
            store.setUnlockedSlotsInsertBeautyunlock(characterId, Math.min(BeautyConfig.capacity(), Math.max(0, slots)));
        } catch (Exception e) {
            log.error("set beauty unlock failed chr={}", characterId, e);
        }
    }

    private static BeautyData fromRow(StoreRow rs) throws Exception {
        return new BeautyData(rs.getInt("characterid"), rs.getInt("slot"), rs.getInt("slottype"),
                rs.getInt("gender"), rs.getInt("skin"), rs.getInt("hair"), rs.getInt("face"),
                rs.getInt("hat"), rs.getInt("top"), rs.getInt("bottom"), rs.getInt("shoes"),
                rs.getInt("weapon"), rs.getInt("cashweapon"));
    }
}
