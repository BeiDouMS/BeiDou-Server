package org.gms.dao.mapper;

import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.PlayerTradeMapper.Entry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PlayerTradeMapperTest {
    private static final Entry FIRST = new Entry(41, 52, 3_000_000_000L, 2000, "a,'item'", 101);
    private static final Entry SECOND = new Entry(52, 41, 77, 0, "other", 102);

    private static int pair(Connection con, Entry first, Entry second) throws SQLException {
        return BorrowedMapper.call(con, PlayerTradeMapper.class, mapper -> mapper.insertPair(first, second));
    }

    @Test void oneStatementBindsBothDirectionsWithoutClosingTheBorrowedConnection() throws Exception {
        var con = mock(Connection.class);
        var ps = mock(PreparedStatement.class);
        when(con.prepareStatement(anyString())).thenReturn(ps);
        when(ps.getUpdateCount()).thenReturn(2);
        assertEquals(2, pair(con, FIRST, SECOND));
        verify(con).prepareStatement(argThat((String sql) ->
                sql.startsWith("INSERT INTO trade_log") && !sql.contains(FIRST.items())));
        verify(ps).execute();
        verify(ps).setInt(1, 41);
        verify(ps).setInt(2, 52);
        verify(ps).setLong(3, FIRST.meso());
        verify(ps).setLong(4, FIRST.fee());
        verify(ps).setString(5, FIRST.items());
        verify(ps).setInt(6, 101);
        verify(ps).setInt(7, 52);
        verify(ps).setInt(8, 41);
        verify(ps).setLong(9, 77);
        verify(ps).setLong(10, 0);
        verify(ps).setString(11, SECOND.items());
        verify(ps).setInt(12, 102);
        verify(con, never()).commit();
        verify(con, never()).rollback();
        verify(con, never()).close();
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
    void singleStatementFailureDoesNotLeaveOneSideAndExternalRollbackIsHonored() throws Exception {
        String schema = "bd_trade_test_" + UUID.randomUUID().toString().replace("-", "");
        String url = "jdbc:mysql://127.0.0.1:" + System.getenv("BD_SCRATCH_MYSQL_PORT") + "/";
        var ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, "root", System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
        try (var root = ds.getConnection(); var ddl = root.createStatement()) {
            ddl.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            try {
                ds.setUrl(url + schema);
                try (var con = ds.getConnection(); var sql = con.createStatement()) {
                    // 仅隔离表添加唯一约束，强制第二行失败。
                    sql.execute("""
                            CREATE TABLE trade_log (
                                charid_from INT PRIMARY KEY, charid_to INT, meso BIGINT,
                                fee BIGINT, items TEXT, mapid INT
                            ) ENGINE=InnoDB
                            """);
                    assertThrows(SQLException.class, () -> pair(con, FIRST, FIRST));
                    assertEquals(0, count(con));
                    con.setAutoCommit(false);
                    assertEquals(2, pair(con, FIRST, SECOND));
                    assertEquals(2, count(con));
                    con.rollback();
                    assertEquals(0, count(con));
                    assertEquals(2, pair(con, FIRST, SECOND));
                    con.commit();
                    try (var observer = ds.getConnection()) {
                        assertEquals(2, count(observer));
                    }
                }
            } finally {
                ddl.execute("DROP DATABASE " + schema);
            }
        }
    }

    private static int count(Connection con) throws SQLException {
        try (var sql = con.createStatement(); var result = sql.executeQuery("SELECT COUNT(*) FROM trade_log")) {
            assertTrue(result.next());
            return result.getInt(1);
        }
    }
}
