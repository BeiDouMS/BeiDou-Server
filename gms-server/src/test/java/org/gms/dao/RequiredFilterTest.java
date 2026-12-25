package org.gms.dao;

import com.mybatisflex.core.query.QueryColumn;
import com.mybatisflex.core.query.QueryWrapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RequiredFilterTest {
    @Test void nullNeverWidensAnIdFilter() {
        for (var condition : java.util.List.of(RequiredFilter.eq("config_id", null),
                RequiredFilter.ge("config_id", null), RequiredFilter.le("config_id", null))) {
            String sql = QueryWrapper.create().from("rewards").where(condition).toSQL();
            assertTrue(sql.contains("WHERE") && sql.contains("IS NULL") && sql.contains("IS NOT NULL")
                    && sql.contains("AND"), sql);
        }
    }

    @Test void independentOptionalTimeBoundsStayGrouped() {
        String sql = QueryWrapper.create().from("events")
                .where(RequiredFilter.eq("event_id", 3).or(RequiredFilter.eq("is_public", 1)))
                .where(new QueryColumn("start_time").isNull().or(RequiredFilter.le("start_time", 10)))
                .where(new QueryColumn("end_time").isNull().or(RequiredFilter.ge("end_time", 10)))
                .toSQL();
        assertEquals(3, sql.split(" OR ").length - 1, sql);
        assertEquals(2, sql.split(" AND ").length - 1, sql);
        assertEquals(3, sql.chars().filter(ch -> ch == '(').count(), sql);
        assertTrue(sql.contains(">= 10") && sql.contains("<= 10") && sql.contains("= 3"), sql);
    }
}
