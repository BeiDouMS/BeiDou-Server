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

import org.gms.client.inventory.VCoreSkillEntry;
import org.gms.util.DatabaseConnection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

public final class VCoreDAO {
    private static final Logger log = LoggerFactory.getLogger(VCoreDAO.class);

    private VCoreDAO() {
    }

    /** 读取角色全部核心（vcores 表）。 */
    public static List<VCoreSkillEntry> loadCores(Connection con, int characterId) throws Exception {
        List<VCoreSkillEntry> list = new ArrayList<>();
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT vcoreid, skill1, skill2, skill3, level, exp, dateexpire, slot, idx, `lock` AS core_lock " +
                        "FROM vcores WHERE characterid = ? ORDER BY id ASC")) {
            ps.setInt(1, characterId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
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
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT fragments FROM vcorefragments WHERE characterid = ?")) {
            ps.setInt(1, characterId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt("fragments") : 0;
            }
        }
    }

    /** 读取角色栏位 extend（vmatrixslots 表；返回长度 SLOT_MAX 的数组，未存行=0）。 */
    public static int[] loadSlotExtend(Connection con, int characterId, int slotMax) throws Exception {
        int[] extend = new int[slotMax];
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT slot, `extend` AS slot_extend FROM vmatrixslots WHERE characterid = ?")) {
            ps.setInt(1, characterId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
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
        try (PreparedStatement del = con.prepareStatement("DELETE FROM vcores WHERE characterid = ?")) {
            del.setInt(1, characterId);
            del.executeUpdate();
        }
        if (cores == null || cores.isEmpty()) {
            return;
        }
        try (PreparedStatement ins = con.prepareStatement(
                "INSERT INTO vcores (characterid, vcoreid, skill1, skill2, skill3, level, exp, " +
                        "dateexpire, slot, idx, `lock`) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            for (VCoreSkillEntry e : cores) {
                ins.setInt(1, characterId);
                ins.setInt(2, e.getVcoreid());
                ins.setInt(3, e.getSkill1());
                ins.setInt(4, e.getSkill2());
                ins.setInt(5, e.getSkill3());
                ins.setInt(6, e.getLevel());
                ins.setInt(7, e.getExp());
                ins.setLong(8, e.getDateExpire());
                ins.setInt(9, e.getSlot());
                ins.setInt(10, e.getIndex());
                ins.setInt(11, e.getLock());
                ins.addBatch();
            }
            ins.executeBatch();
        }
    }

    /** 覆盖写入碎片余额。 */
    public static void saveFragments(Connection con, int characterId, int fragments) throws Exception {
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO vcorefragments (characterid, fragments) VALUES (?, ?) AS new " +
                        "ON DUPLICATE KEY UPDATE fragments = new.fragments")) {
            ps.setInt(1, characterId);
            ps.setInt(2, fragments);
            ps.executeUpdate();
        }
    }

    /** 覆盖写入栏位 extend（仅写 extend>0 的栏位，减少行数）。 */
    public static void saveSlotExtend(Connection con, int characterId, int[] extend) throws Exception {
        try (PreparedStatement del = con.prepareStatement("DELETE FROM vmatrixslots WHERE characterid = ?")) {
            del.setInt(1, characterId);
            del.executeUpdate();
        }
        if (extend == null) {
            return;
        }
        try (PreparedStatement ins = con.prepareStatement(
                "INSERT INTO vmatrixslots (characterid, slot, `index`, `extend`, `unlock`) VALUES (?, ?, -1, ?, 0)")) {
            for (int i = 0; i < extend.length; i++) {
                if (extend[i] <= 0) {
                    continue;
                }
                ins.setInt(1, characterId);
                ins.setInt(2, i);
                ins.setInt(3, extend[i]);
                ins.addBatch();
            }
            ins.executeBatch();
        }
    }

    /** 一次性加载某人全部 V 核心数据（打开一个 connection，交给调用方填缓存）。 */
    public static boolean loadAll(int characterId, int slotMax,
                               java.util.function.Consumer<List<VCoreSkillEntry>> coresSetter,
                               java.util.function.IntConsumer fragmentsSetter,
                               java.util.function.Consumer<int[]> extendSetter) {
        List<VCoreSkillEntry> cores;
        int fragments;
        int[] extend;
        try (Connection con = DatabaseConnection.getConnection()) {
            cores = loadCores(con, characterId);
            fragments = loadFragments(con, characterId);
            extend = loadSlotExtend(con, characterId, slotMax);
        } catch (Exception e) {
            log.warn("[V核心] 载入失败 cid={}: {}", characterId, e.getMessage());
            return false;
        }
        // 三项全部成功后再发布，防止半份快照被当成可保存的角色数据。
        coresSetter.accept(cores);
        fragmentsSetter.accept(fragments);
        extendSetter.accept(extend);
        return true;
    }

    /** 一次性保存某人全部 V 核心数据（打开一个 connection，单事务）。 */
    public static boolean saveAll(int characterId, List<VCoreSkillEntry> cores, int fragments, int[] extend) {
        try (Connection con = DatabaseConnection.getConnection()) {
            boolean oldAuto = con.getAutoCommit();
            con.setAutoCommit(false);
            try {
                saveCores(con, characterId, cores);
                saveFragments(con, characterId, fragments);
                saveSlotExtend(con, characterId, extend);
                con.commit();
            } catch (Exception e) {
                con.rollback();
                throw e;
            } finally {
                con.setAutoCommit(oldAuto);
            }
        } catch (Exception e) {
            log.warn("[V核心] 保存失败 cid={}: {}", characterId, e.getMessage());
            return false;
        }
        return true;
    }
}
