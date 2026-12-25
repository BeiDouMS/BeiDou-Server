/*
 * 神秘/奥术之力 + 神秘徽章 6 槽解锁状态 持久化 DAO（s9 本地；V1.11.33 + V1.11.40 migration）。
 *
 * 设计：静态原生 JDBC（镜像 HexaDAO.java / VCoreDAO.java 的静态工具风格），不引入 Spring bean，
 * 这样 ArcaneForceService（静态工具类、无 Spring）可直接调用。写入策略为单表 UPSERT
 * （character_force 主键 characterid，一角色一行；ON DUPLICATE KEY UPDATE 全量覆盖 7 列）。
 *
 * 门禁（PLAN-ARCANE §6.5）：业务 SQL 走 migration（V1.11.40__arcane_force_level.sql），
 * 由 Flyway 随部署执行；Agent 只生成脚本不执行；测试数据由 lead 用 dbx 改。
 * 因此本 DAO 所有方法 best-effort：表/列不存在或连接异常时 WARN 降级，
 * 绝不抛出到登录/升级主链路（与 HexaDAO.loadAll:134-147 / saveAll:149-167 的 catch 语义一致）。
 *
 * 兼容：若 V1.11.40 未执行，SELECT 只取旧两列，新增列走 try-catch 逐个降级为默认 0；
 *       UPSERT 先写旧两列（V1.11.33 可用），再 try 写新列，失败只告警不影响基础数值。
 *
 * 安全：所有 SQL 用 ? 占位符；只操作 character_force 一张表。
 */
package org.gms.dao;

import org.gms.dao.JdbcStatements;
import org.gms.util.DatabaseConnection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** 神秘/奥术之力持久化：single-row UPSERT + best-effort 降级，对齐 HexaDAO 风格。 */
public final class ArcaneForceDAO {
    private static final Logger log = LoggerFactory.getLogger(ArcaneForceDAO.class);

    /** Service 与 DAO 之间的纯数据载体（7 列，与 character_force 一一对应）。 */
    public record ForceRow(int arcaneForce, int authenticForce, int arcaneLevel,
                           int authenticLevel, int mysticUnlockMask, int mysticProgress,
                           int mysticLevelGate) {
        public static ForceRow empty() {
            return new ForceRow(0, 0, 0, 0, 0, 0, DEFAULT_GATE);
        }
    }

    /** 默认门槛（与 V1.11.40 mysticLevelGate DEFAULT 200 对齐；门控关闭用 0）。 */
    public static final int DEFAULT_GATE = 200;

    private ArcaneForceDAO() {
    }

    /**
     * 读一行（best-effort）。表不存在/连接失败返回 null；V1.11.40 新列缺失时逐列降级为默认。
     */
    public static ForceRow load(int characterId) {
        try (Connection con = DatabaseConnection.getConnection()) {
            return loadFrom(con, characterId);
        } catch (Exception e) {
            log.warn("[神秘之力] 载入失败（表可能未建）cid={}: {}", characterId, e.getMessage());
            return null;
        }
    }

    private static ForceRow loadFrom(Connection con, int characterId) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(
                JdbcStatements.sql(ArcaneForceDAO.class, "loadFromSelectCharacterForce"))) {
            ps.setInt(1, characterId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                int arcane = rs.getInt("arcaneForce");
                int authentic = rs.getInt("authenticForce");
                // V1.11.40 新列逐列兜底：未执行 migration 时保持旧数值不丢，新字段取默认。
                int arcaneLv = getIntOrDefault(rs, "arcaneLevel", 0);
                int authenticLv = getIntOrDefault(rs, "authenticLevel", 0);
                int unlockMask = getIntOrDefault(rs, "mysticUnlockMask", 0);
                int progress = getIntOrDefault(rs, "mysticProgress", 0);
                int gate = getIntOrDefault(rs, "mysticLevelGate", DEFAULT_GATE);
                return new ForceRow(arcane, authentic, arcaneLv, authenticLv, unlockMask, progress, gate);
            }
        }
    }

    /** 新列可能不存在：单列 try-catch 降级，避免整行读取失败。 */
    private static int getIntOrDefault(ResultSet rs, String column, int def) {
        try {
            return rs.getInt(column);
        } catch (SQLException missing) {
            return def;
        }
    }

    /**
     * 全量覆盖写（best-effort）。先写 V1.11.33 旧两列（保证基础数值可落地），
     * 再尝试写 V1.11.40 新列；新列缺失只 WARN，不影响基础数值保存。
     */
    public static void save(int characterId, ForceRow row) {
        try (Connection con = DatabaseConnection.getConnection()) {
            // 第一步：旧两列 UPSERT（V1.11.33 即可用）。
            try (PreparedStatement ps = con.prepareStatement(
                    JdbcStatements.sql(ArcaneForceDAO.class, "saveInsertCharacterForce"))) {
                ps.setInt(1, characterId);
                ps.setInt(2, row.arcaneForce());
                ps.setInt(3, row.authenticForce());
                ps.executeUpdate();
            }
            // 第二步：新列 UPSERT（V1.11.40 可用时覆盖；未执行则 WARN 降级）。
            try (PreparedStatement ps = con.prepareStatement(
                    JdbcStatements.sql(ArcaneForceDAO.class, "saveUpdateCharacterForce"))) {
                ps.setInt(1, row.arcaneLevel());
                ps.setInt(2, row.authenticLevel());
                ps.setInt(3, row.mysticUnlockMask());
                ps.setInt(4, row.mysticProgress());
                ps.setInt(5, row.mysticLevelGate());
                ps.setInt(6, characterId);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            log.warn("[神秘之力] 保存失败（表可能未建）cid={}: {}", characterId, e.getMessage());
        }
    }
}
