package org.gms.server.beauty;

import org.gms.dao.JdbcStatements;
import lombok.extern.slf4j.Slf4j;
import org.gms.util.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

/** 美容院造型槽存储（DB 权威，照 v83 语义移植到 s9）。 */
@Slf4j
public final class BeautyStorage {
    private BeautyStorage() {}

    public static List<BeautyData> loadAll(int characterId) {
        List<BeautyData> out = new ArrayList<>();
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(
                     JdbcStatements.sql(BeautyStorage.class, "loadAllSelectBeautystorage"))) {
            ps.setInt(1, characterId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(fromResultSet(rs));
            }
        } catch (Exception e) {
            log.error("load beauty slots failed chr={}", characterId, e);
        }
        return out;
    }

    public static void save(BeautyData d) {
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(
                     JdbcStatements.sql(BeautyStorage.class, "saveInsertBeautystorage"))) {
            ps.setInt(1, d.characterId()); ps.setInt(2, d.slot()); ps.setInt(3, d.type());
            ps.setInt(4, d.gender()); ps.setInt(5, d.skin()); ps.setInt(6, d.hair());
            ps.setInt(7, d.face()); ps.setInt(8, d.hat()); ps.setInt(9, d.top());
            ps.setInt(10, d.bottom()); ps.setInt(11, d.shoes()); ps.setInt(12, d.weapon());
            ps.setInt(13, d.cashWeapon());
            ps.executeUpdate();
        } catch (Exception e) {
            log.error("save beauty slot failed chr={} slot={} type={}", d.characterId(), d.slot(), d.type(), e);
        }
    }

    public static void delete(int characterId, int slot, int type) {
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(
                     JdbcStatements.sql(BeautyStorage.class, "deleteDeleteBeautystorage"))) {
            ps.setInt(1, characterId); ps.setInt(2, slot); ps.setInt(3, type);
            ps.executeUpdate();
        } catch (Exception e) {
            log.error("delete beauty slot failed chr={}", characterId, e);
        }
    }

    public static int getUnlockedSlots(int characterId) {
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(BeautyStorage.class, "getUnlockedSlotsSelectBeautyunlock"))) {
            ps.setInt(1, characterId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt("slots");
            }
        } catch (Exception e) {
            log.error("get beauty unlock failed chr={}", characterId, e);
        }
        return 0;
    }

    public static void setUnlockedSlots(int characterId, int slots) {
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(
                     JdbcStatements.sql(BeautyStorage.class, "setUnlockedSlotsInsertBeautyunlock"))) {
            ps.setInt(1, characterId);
            // 容量取服务端配置（默认60/硬上限60），配置从大改小时自动夹到新上限，不越界。
            ps.setInt(2, Math.min(BeautyConfig.capacity(), Math.max(0, slots)));
            ps.executeUpdate();
        } catch (Exception e) {
            log.error("set beauty unlock failed chr={}", characterId, e);
        }
    }

    private static BeautyData fromResultSet(ResultSet rs) throws Exception {
        return new BeautyData(rs.getInt("characterid"), rs.getInt("slot"), rs.getInt("slottype"),
                rs.getInt("gender"), rs.getInt("skin"), rs.getInt("hair"), rs.getInt("face"),
                rs.getInt("hat"), rs.getInt("top"), rs.getInt("bottom"), rs.getInt("shoes"),
                rs.getInt("weapon"), rs.getInt("cashweapon"));
    }
}
