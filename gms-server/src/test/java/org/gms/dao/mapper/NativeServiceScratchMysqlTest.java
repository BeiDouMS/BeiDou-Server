package org.gms.dao.mapper;

import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.gms.dao.model.GeneratedId;
import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.AllianceDataService;
import org.gms.service.persistence.FredrickDataService;
import org.gms.service.persistence.MonsterBookDataService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.IntStream;
import java.sql.SQLException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 只在专属临时库内构造主键、分批和空列样本，无真实账号。 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_DATADIR", matches = ".+")
class NativeServiceScratchMysqlTest {
    @Test void generatedKeysNullableProjectionsAndChunkedBatchShareTheOuterTransaction() throws Exception {
        int port = Integer.parseInt(System.getenv("BD_SCRATCH_MYSQL_PORT"));
        assertTrue(port >= 1024 && port <= 65535 && port != 3306 && port != 33060);
        var data = Path.of(System.getenv("BD_SCRATCH_MYSQL_DATADIR")).toRealPath();
        var base = "jdbc:mysql://127.0.0.1:" + port + "/";
        var options = "?connectTimeout=5000&socketTimeout=15000&rewriteBatchedStatements=true";
        var ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", base + options, "root",
                System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
        String schema = "bd_native_" + UUID.randomUUID().toString().replace("-", "");
        try (var control = ds.getConnection(); var admin = control.createStatement()) {
            try (var rows = admin.executeQuery("SELECT @@datadir,@@port,@@bind_address,VERSION()")) {
                assertTrue(rows.next());
                assertTrue(Files.isSameFile(data, Path.of(rows.getString(1))));
                assertEquals(port, rows.getInt(2));
                assertEquals("127.0.0.1", rows.getString(3));
                assertTrue(rows.getString(4).startsWith("8."));
            }
            admin.execute("CREATE DATABASE " + schema);
            ds.setUrl(base + schema + options);
            try (AutoCloseable cleanup = () -> admin.execute("DROP DATABASE " + schema);
                 var con = ds.getConnection(); var sql = con.createStatement()) {
                assertEquals(schema, con.getCatalog());
                sql.execute("CREATE TABLE alliance(id BIGINT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(20), capacity INT)");
                sql.execute("CREATE TABLE monsterbook(charid INT,cardid INT,level INT,PRIMARY KEY(charid,cardid))");
                sql.execute("CREATE TABLE inventoryitems(inventoryitemid INT PRIMARY KEY, quantity INT, inventorytype INT,"
                        + " petid INT, type INT, characterid INT)");
                sql.execute("CREATE TABLE inventorymerchant(inventoryitemid INT PRIMARY KEY,bundles INT)");
                sql.execute("INSERT INTO inventoryitems VALUES(12,2,3,NULL,6,8)");
                con.setAutoCommit(false);
                try (var guild = AllianceDataService.using(con); var book = MonsterBookDataService.using(con);
                     var merchant = FredrickDataService.using(con)) {
                    var key = new GeneratedId();
                    assertEquals(1, guild.create("one", 1, "one", key));
                    assertEquals(1L, key.required());
                    var duplicate = new GeneratedId();
                    assertEquals(0, guild.create("one", 1, "one", duplicate));
                    assertThrows(SQLException.class, duplicate::required);

                    var row = StoreRow.required(merchant.manifestSelectInventoryitems(6, 8, true));
                    assertEquals(12, row.getInt(1));
                    assertNull(row.getObject(2));
                    assertEquals(2, row.getInt(3));
                    assertNull(row.getObject("PETID"));
                    assertNull(row.getObject(5));

                    var cards = IntStream.range(0, 513)
                            .mapToObj(id -> new MonsterBookDataService.SaveCardsInsertMonsterbookRow(3, id, 2, 2))
                            .toList();
                    book.saveCardsInsertMonsterbookBatch(cards);
                    try (var result = sql.executeQuery("SELECT COUNT(*) FROM monsterbook")) {
                        assertTrue(result.next());
                        assertEquals(513, result.getInt(1));
                    }
                }
                assertFalse(con.getAutoCommit());
                con.rollback();
                try (var result = sql.executeQuery("SELECT (SELECT COUNT(*) FROM monsterbook) + (SELECT COUNT(*) FROM alliance)")) {
                    assertTrue(result.next());
                    assertEquals(0, result.getInt(1));
                }
            }
        }
    }
}
