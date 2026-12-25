package org.gms.dao.model;

import java.sql.SQLException;

public final class GeneratedId {
    private Long value;
    public void setValue(Long value) { this.value = value; }
    public Long getValue() { return value; }
    public long required() throws SQLException {
        if (value == null || value <= 0) throw new SQLException("Missing generated key", "02000");
        return value;
    }
}
