package org.gms.service;

import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.MonsterDropMapper;
import org.gms.dao.mapper.MonsterDropMapper.Range;
import org.gms.dao.mapper.MonsterDropMapper.Source;
import org.gms.util.DatabaseConnection;

import java.sql.SQLException;
import java.util.List;

/** 脚本只传分类范围或物品编号，查名和交互前释放连接。 */
public final class DropCatalog {
    private DropCatalog() {}

    public static Range range(int low, int high) {
        if (low < 0 || high < low) throw new IllegalArgumentException("Invalid item range");
        return new Range(low, high);
    }

    public static List<Integer> items(List<Range> ranges) throws SQLException {
        if (ranges.isEmpty()) return List.of();
        try (var con = DatabaseConnection.getConnection()) {
            return BorrowedMapper.call(con, MonsterDropMapper.class, mapper -> mapper.itemIds(ranges));
        }
    }

    public static List<Source> monsters(int itemId) throws SQLException {
        try (var con = DatabaseConnection.getConnection()) {
            return BorrowedMapper.call(con, MonsterDropMapper.class, mapper -> mapper.sources(itemId));
        }
    }
}
