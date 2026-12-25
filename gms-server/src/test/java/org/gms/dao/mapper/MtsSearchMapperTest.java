package org.gms.dao.mapper;

import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MtsSearchMapperTest {
    @Test void countAndListingsBindTheSameFilters() {
        assertEquals(2, MtsSearchMapper.pages(17));
        assertEquals(1, MtsSearchMapper.pages(16));
        assertEquals(0, MtsSearchMapper.pages(0));
        var config = new Configuration();
        config.addMapper(MtsSearchMapper.class);
        for (var f : List.of(new MtsSearchMapper.Filter(1, 0, null, null, 0),
                new MtsSearchMapper.Filter(1, 0, "O'Brien_%", null, 32),
                new MtsSearchMapper.Filter(1, 2, null, "[]", 0),
                new MtsSearchMapper.Filter(1, 1, null, "[1001,1002]", 16))) {
            String prefix = MtsSearchMapper.class.getName() + ".";
            String search = config.getMappedStatement(prefix + "search").getBoundSql(f).getSql();
            String count = config.getMappedStatement(prefix + "count").getBoundSql(f).getSql();
            assertEquals(count.substring(count.indexOf("FROM")).trim(),
                    search.substring(search.indexOf("FROM"), search.indexOf("ORDER BY")).trim());
            assertEquals(f.itemIds() != null, search.contains("JSON_TABLE(?"));
            assertEquals(f.seller() != null, search.contains("LOCATE(?"));
            assertEquals(f.type() != 0, search.contains("`type` = ?"));
            assertFalse(search.contains("O'Brien"));
            assertFalse(search.contains("1002"));
        }
    }
}
