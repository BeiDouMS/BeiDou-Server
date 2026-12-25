package org.gms.dao.model;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;

/** 已脱离数据库连接的查询结果。保留投影顺序，兼容历史库的列名大小写。 */
public final class StoreRow extends LinkedHashMap<String, Object> {
    public static StoreRow first(List<StoreRow> rows) {
        return rows.isEmpty() ? null : rows.getFirst();
    }

    public static StoreRow required(List<StoreRow> rows) throws SQLException {
        if (rows.isEmpty()) throw new SQLException("Missing query result", "02000");
        return rows.getFirst();
    }

    public Object getObject(int index) throws SQLException { return value(index); }

    public Object getObject(String column) throws SQLException {
        if (containsKey(column)) return get(column);
        for (var entry : entrySet()) {
            if (entry.getKey().equalsIgnoreCase(column)) return entry.getValue();
        }
        throw new SQLException(column, "42S22");
    }

    private Object value(Object column) throws SQLException {
        if (column instanceof Integer index) {
            int i = 1;
            for (Object entry : values()) if (i++ == index) return entry;
            throw new SQLException(index.toString(), "S1002");
        }
        return getObject((String) column);
    }

    private Number number(Object column) throws SQLException {
        Object value = value(column);
        if (value == null) return 0;
        if (value instanceof Number n) return n;
        if (value instanceof Boolean b) return b ? 1 : 0;
        try {
            return new BigDecimal(value.toString());
        } catch (NumberFormatException invalid) {
            throw new SQLException(column.toString(), "22018", invalid);
        }
    }

    public int getInt(Object key) throws SQLException { return number(key).intValue(); }
    public long getLong(Object key) throws SQLException { return number(key).longValue(); }
    public short getShort(Object key) throws SQLException { return number(key).shortValue(); }
    public byte getByte(Object key) throws SQLException { return number(key).byteValue(); }
    public double getDouble(Object key) throws SQLException { return number(key).doubleValue(); }
    public boolean getBoolean(Object key) throws SQLException { return number(key).longValue() != 0; }

    public String getString(Object key) throws SQLException {
        Object value = value(key);
        return value == null ? null : value.toString();
    }

    public Timestamp getTimestamp(Object key) throws SQLException {
        Object value = value(key);
        if (value == null || value instanceof Timestamp) return (Timestamp) value;
        if (value instanceof LocalDateTime date) return Timestamp.valueOf(date);
        throw new SQLException(key.toString(), "22007");
    }
}
