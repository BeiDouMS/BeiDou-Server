/*
 * V 矩阵核心持久化 DAO（s9 本地；V1.11.32__vcore.sql 三表）。
 *
 * 设计：静态原生 JDBC（镜像 SessionDAO / AuctionService 的静态工具风格），不引入 Spring bean，
 * 这样 VCoreService（静态工具类、无 Spring）可直接调用。写入策略为「按 characterid 先删后插」，
 * 因为 197 VCoreSkillEntry 无稳定独立 id 且 craft 可生成多个相同 vcoreid 的核心，
 * 无法用 (characterid, vcoreid) 做唯一键。
 *
 * 安全：所有 SQL 均用 ? 占位符；只操作 vcores / vmatrixslots / vcorefragments 三张 V 核心表。
 */
package org.gms.dao;

import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.VCoreDataService;

import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ItemFactory;
import org.gms.service.ItemContainerVersion;
import org.gms.client.inventory.VCoreSkillEntry;
import org.gms.util.Pair;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

public final class VCoreDAO {
    private static final Logger log = LoggerFactory.getLogger(VCoreDAO.class);

    private VCoreDAO() {
    }

    /** 读取角色全部核心（vcores 表）。 */
    public static List<VCoreSkillEntry> loadCores(Connection con, int characterId) throws Exception {
        List<VCoreSkillEntry> list = new ArrayList<>();
        {
            {
                for (StoreRow rs : VCoreDataService.using(con).loadCoresSelectVcores(characterId)) {
                    list.add(new VCoreSkillEntry(
                            rs.getInt("vcoreid"), rs.getInt("level"), rs.getInt("exp"),
                            rs.getInt("skill1"), rs.getInt("skill2"), rs.getInt("skill3"),
                            rs.getLong("dateexpire"), rs.getInt("slot"), rs.getInt("idx"),
                            rs.getInt("core_lock")));
                }
            }
        }
        return list;
    }

    /** 读取角色碎片余额（vcorefragments 表；无行返回 0）。 */
    public static int loadFragments(Connection con, int characterId) throws Exception {
        {
            {
                StoreRow rs = StoreRow.first(VCoreDataService.using(con).loadFragmentsSelectVcorefragments(characterId));
                return rs != null ? rs.getInt("fragments") : 0;
            }
        }
    }

    /** 读取角色栏位 extend（vmatrixslots 表；返回长度 SLOT_MAX 的数组，未存行=0）。 */
    public static int[] loadSlotExtend(Connection con, int characterId, int slotMax) throws Exception {
        int[] extend = new int[slotMax];
        {
            {
                for (StoreRow rs : VCoreDataService.using(con).loadSlotExtendSelectVmatrixslots(characterId)) {
                    int slot = rs.getInt("slot");
                    if (slot >= 0 && slot < slotMax) {
                        extend[slot] = rs.getInt("slot_extend");
                    }
                }
            }
        }
        return extend;
    }

    /** 覆盖写入角色全部核心（先删后插，同一 connection 由调用方控制事务）。 */
    public static void saveCores(Connection con, int characterId, List<VCoreSkillEntry> cores) throws Exception {
        VCoreDataService.using(con).saveCoresDeleteVcores(characterId);
        if (cores == null || cores.isEmpty()) {
            return;
        }
        {
            var pending = new ArrayList<VCoreDataService.SaveCoresInsertVcoresRow>();
            for (VCoreSkillEntry e : cores) {
                pending.add(new VCoreDataService.SaveCoresInsertVcoresRow(characterId, e.getVcoreid(), e.getSkill1(), e.getSkill2(), e.getSkill3(), e.getLevel(), e.getExp(), e.getDateExpire(), e.getSlot(), e.getIndex(), e.getLock()));
            }
            VCoreDataService.using(con).saveCoresInsertVcoresBatch(pending);
        }
    }

    /** 覆盖写入碎片余额。 */
    public static void saveFragments(Connection con, int characterId, int fragments) throws Exception {
        VCoreDataService.using(con).saveFragmentsInsertVcorefragments(characterId, fragments);
    }

    /** 覆盖写入栏位 extend（仅写 extend>0 的栏位，减少行数）。 */
    public static void saveSlotExtend(Connection con, int characterId, int[] extend) throws Exception {
        VCoreDataService.using(con).saveSlotExtendDeleteVmatrixslots(characterId);
        if (extend == null) {
            return;
        }
        {
            var pending = new ArrayList<VCoreDataService.SaveSlotExtendInsertVmatrixslotsRow>();
            for (int i = 0; i < extend.length; i++) {
                if (extend[i] <= 0) {
                    continue;
                }

                pending.add(new VCoreDataService.SaveSlotExtendInsertVmatrixslotsRow(characterId, i, extend[i]));
            }
            VCoreDataService.using(con).saveSlotExtendInsertVmatrixslotsBatch(pending);
        }
    }

    /** 一次性加载某人全部 V 核心数据（打开一个 connection，交给调用方填缓存）。 */
    public static boolean loadAll(int characterId, int slotMax,
                               Consumer<List<VCoreSkillEntry>> coresSetter,
                               IntConsumer fragmentsSetter,
                               Consumer<int[]> extendSetter) {
        return loadAll(characterId, slotMax, coresSetter, fragmentsSetter, extendSetter, value -> {});
    }

    // 旧槽均为非负，-1 行的 index 只存 282 的 V 点。197 的 fragments 保持原单位。
    public static boolean loadAll(int characterId, int slotMax, Consumer<List<VCoreSkillEntry>> coresSetter,
                                  IntConsumer fragmentsSetter, Consumer<int[]> extendSetter, IntConsumer pointsSetter) {
        List<VCoreSkillEntry> cores;
        int points = 0;
        int fragments;
        int[] extend;
        try (var store = VCoreDataService.open()) {
            cores = loadCores(store.connection(), characterId);
            fragments = loadFragments(store.connection(), characterId);
            extend = loadSlotExtend(store.connection(), characterId, slotMax);
            {
                {
                    StoreRow rs = StoreRow.first(store.loadAllSelectVmatrixslots(characterId));
                    if (rs != null) points = rs.getInt(1);
                    if (points < 0 || points > 9999) return false;
                }
            }
        } catch (Exception e) {
            log.warn("[V核心] 载入失败 cid={}: {}", characterId, e.getMessage());
            return false;
        }
        // 三项全部成功后再发布，防止半份快照被当成可保存的角色数据。
        coresSetter.accept(cores);
        fragmentsSetter.accept(fragments);
        extendSetter.accept(extend);
        pointsSetter.accept(points);
        return true;
    }

    /** 一次性保存某人全部 V 核心数据（打开一个 connection，单事务）。 */
    public static boolean saveAll(int characterId, List<VCoreSkillEntry> cores, int fragments, int[] extend) {
        return saveAll(characterId, cores, fragments, extend, -1, null);
    }

    // 点数变动与宝石扣除在同一个事务，任何一项回滚都不发布新快照。
    public static boolean saveAll(int characterId, List<VCoreSkillEntry> cores, int fragments, int[] extend,
                                  int points, List<Pair<Item, InventoryType>> projected) {
        return saveAll(characterId, cores, fragments, extend, points, projected, null);
    }

    public static boolean saveAll(int characterId, List<VCoreSkillEntry> cores, int fragments, int[] extend,
                                  int points, List<Pair<Item, InventoryType>> projected, ItemContainerVersion version) {
        if (points < -1 || points > 9999 || projected != null && (points <= 0 || version == null)) return false;
        try (var store = VCoreDataService.open()) {
            boolean oldAuto = store.connection().getAutoCommit();
            store.connection().setAutoCommit(false);
            try {
                saveCores(store.connection(), characterId, cores);
                saveFragments(store.connection(), characterId, fragments);
                saveSlotExtend(store.connection(), characterId, extend);
                if (points >= 0) {
                    store.saveAllInsertVmatrixslots(characterId, points, points);
                }
                var versions = new ItemContainerVersion.Batch();
                if (projected != null) ItemFactory.INVENTORY.saveItems(projected, characterId, store.connection(), version, versions);
                store.connection().commit();
                versions.committed();
            } catch (Exception e) {
                store.connection().rollback();
                throw e;
            } finally {
                store.connection().setAutoCommit(oldAuto);
            }
        } catch (Exception e) {
            log.warn("[V核心] 保存失败 cid={}: {}", characterId, e.getMessage());
            return false;
        }
        return true;
    }
}
