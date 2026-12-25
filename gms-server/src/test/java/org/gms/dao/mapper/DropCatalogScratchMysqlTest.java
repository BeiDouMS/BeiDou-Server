package org.gms.dao.mapper;

import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.gms.dao.BorrowedMapper;
import org.gms.service.DropCatalog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class DropCatalogScratchMysqlTest {
    @Test void categoryDeduplicatesAndSourceLookupPreservesChanceAndQuest() throws Exception {
        String url = "jdbc:mysql://127.0.0.1:" + System.getenv("BD_SCRATCH_MYSQL_PORT") + "/";
        var ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, "root", System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
        String schema = "bd_drops_test_" + UUID.randomUUID().toString().replace("-", "");
        try (var admin = ds.getConnection(); var ddl = admin.createStatement()) {
            ddl.execute("CREATE DATABASE " + schema);
            ds.setUrl(url + schema);
            try (var con = ds.getConnection(); var sql = con.createStatement()) {
                sql.execute("CREATE TABLE drop_data(itemid INT,dropperid INT,chance INT,questid INT,minimum_quantity INT,maximum_quantity INT)");
                sql.execute("INSERT INTO drop_data VALUES (101,1,200,NULL,1,2),(101,2,500,9,1,3),(104,3,80,0,2,2),(110,4,20,0,1,1)");
                var ranges = List.of(DropCatalog.range(100, 102), DropCatalog.range(104, 105));
                BorrowedMapper.call(con, MonsterDropMapper.class, mapper -> {
                    assertEquals(List.of(101, 104), mapper.itemIds(ranges));
                    assertTrue(mapper.itemIds(List.of()).isEmpty());
                    assertEquals(List.of(new MonsterDropMapper.Source(2, 500, 9),
                            new MonsterDropMapper.Source(1, 200, 0)), mapper.sources(101));
                    assertEquals(101, mapper.byMonster(1).getFirst().itemId);
                    return null;
                });
            } finally {
                ddl.execute("DROP DATABASE " + schema);
            }
        }
    }
}
