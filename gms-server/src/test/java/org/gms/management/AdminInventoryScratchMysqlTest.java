package org.gms.management;

import com.mybatisflex.core.datasource.FlexDataSource;
import com.mybatisflex.spring.FlexSqlSessionFactoryBean;
import com.mybatisflex.spring.FlexTransactionManager;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.gms.dao.mapper.InventoryAdminMapper;
import org.gms.exception.BizException;
import org.gms.management.InventoryAdminService.Change;
import org.gms.management.InventoryAdminService.Item;
import org.gms.management.InventoryAdminService.Operation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 独立临时 MySQL 8，使用真实背包建表脚本和 Flex 事务。游戏在线状态与名称查询不接真实游戏服。 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class AdminInventoryScratchMysqlTest {
    private final InventoryAdminRuntime game = mock(InventoryAdminRuntime.class);
    private InventoryAdminService service;

    @Test void ownershipOfflineGuardsOptimisticConcurrencyAndRollback() throws Exception {
        String schema = "bd_inventory_test_" + UUID.randomUUID().toString().replace("-", "");
        String url = "jdbc:mysql://127.0.0.1:" + System.getenv("BD_SCRATCH_MYSQL_PORT") + "/";
        var ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, "root", System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
        try (var root = ds.getConnection(); var sql = root.createStatement()) {
            sql.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            ds.setUrl(url + schema);
            try (var connection = ds.getConnection(); var fixture = connection.createStatement()) {
                ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V1.0.17__create_inventory.sql"));
                seed(fixture);
                ScriptUtils.executeSqlScript(connection,
                        new ClassPathResource("db/migration/V1.12.111__item_container_version.sql"));
                var factory = new FlexSqlSessionFactoryBean();
                factory.setDataSource(new FlexDataSource("inventory_scratch", ds, false));
                var sessions = new SqlSessionTemplate(Objects.requireNonNull(factory.getObject()));
                sessions.getConfiguration().setMapUnderscoreToCamelCase(true);
                sessions.getConfiguration().addMapper(InventoryAdminMapper.class);
                service = new InventoryAdminService(sessions.getMapper(InventoryAdminMapper.class), game,
                        new FlexTransactionManager());
                when(game.itemName(anyInt())).thenReturn("test");
                when(game.stackLimit(2000000)).thenReturn(100);
                ownershipAndOnline(fixture);
                assertRevision(fixture, 1); // 失败的离线修改不能推进版本
                raceForOneVersion();
                assertRevision(fixture, 3); // 六个并发编辑仅一笔成功，随后一次删除
                equipmentAndRemoval(fixture);
            } finally {
                sql.execute("DROP DATABASE " + schema);
            }
        }
    }

    private void seed(Statement sql) throws Exception {
        sql.execute("CREATE TABLE accounts(id INT PRIMARY KEY,loggedin INT NOT NULL)");
        sql.execute("CREATE TABLE characters(id INT PRIMARY KEY,accountid INT,name VARCHAR(13),world INT)");
        sql.execute("INSERT INTO accounts VALUES (1,0),(2,0)");
        sql.execute("INSERT INTO characters VALUES(10,1,'Alice',0),(11,1,'Alice2',0),(12,2,'Bob',0)");
        sql.execute("ALTER TABLE inventoryequipment ADD COLUMN starForce INT NOT NULL DEFAULT 0");
        sql.execute("""
                INSERT INTO inventoryitems (inventoryitemid,type,characterid,itemid,inventorytype,position,
                  quantity,owner,petid,flag,expiration,giftFrom) VALUES
                (101,1,10,2000000,2,1,3,'',-1,0,9223372036854775807,''),
                (102,1,10,1002024,-1,-1,1,'',-1,9,-1,'source'),
                (103,1,10,5000001,5,1,1,'',32,0,-1,''),
                (104,2,10,2000000,2,2,3,'',-1,0,-1,''),
                (105,1,12,2000000,2,1,4,'',-1,0,-1,''),
                (106,1,10,1002024,1,1,1,'',-1,0,-1,''),
                (107,1,10,1112000,1,2,1,'',-1,0,-1,''),
                (108,1,10,1002025,1,3,1,'',-1,0,-1,''),
                (109,1,10,1002026,2,4,1,'',-1,0,-1,'')
                """);
        sql.execute("""
                INSERT INTO inventoryequipment(inventoryitemid,watk,`int`,ringid,starForce)
                VALUES (102,3,5,-1,9),(107,0,0,51,0),(108,0,0,-1,0),(108,0,0,-1,0),(109,0,0,-1,0)
                """);
    }

    private void ownershipAndOnline(Statement sql) throws Exception {
        var page = service.characters(null, "Alice", 2, 1);
        assertEquals(2, page.total());
        assertEquals(11, page.records().getFirst().characterId());
        assertEquals(0, service.characters(null, "%", 1, 20).total());
        assertEquals(2, service.items(10, 2).items().size());
        assertEquals(3, service.items(10, 1).items().size());
        assertTrue(service.items(10, 1).items().stream().noneMatch(Item::editable));
        var pet = item(5, "103");
        assertFalse(pet.removable());
        assertThrows(BizException.class, () -> service.change(Operation.REMOVE, remove(pet)));
        var malformed = item(2, "109");
        assertThrows(BizException.class, () -> service.change(Operation.EDIT, count(malformed, 3)));
        var item = item(2, "101");
        assertEquals(-1, item.expiration());
        assertThrows(BizException.class, () -> service.change(Operation.EDIT, count(item, 101)));
        assertEquals(Long.toString(Long.MAX_VALUE), item.expirationRaw());
        assertThrows(BizException.class, () -> service.change(Operation.EDIT,
                new Change(10, "101", item.revision(), 1, 0L, null)));
        assertThrows(BizException.class, () -> service.change(Operation.EDIT,
                new Change(10, "101", item.revision(), 1, -1L, Map.of("str", 1))));
        assertThrows(BizException.class, () -> service.change(Operation.REMOVE,
                new Change(12, item.id(), item.revision(), null, null, null)));
        assertThrows(BizException.class, () -> service.change(Operation.REMOVE,
                new Change(10, "104", item.revision(), null, null, null)));
        sql.execute("UPDATE accounts SET loggedin=1 WHERE id=1");
        assertTrue(service.items(10, 2).online());
        assertThrows(BizException.class, () -> service.change(Operation.EDIT, count(item, 5)));
        sql.execute("UPDATE accounts SET loggedin=0 WHERE id=1");
        when(game.active(eq(1), argThat(ids -> ids != null && Set.copyOf(ids).equals(Set.of(10, 11)))))
                .thenReturn(true, false, true, false);
        assertThrows(BizException.class, () -> service.change(Operation.EDIT, count(item, 5)));
        // 模拟写入期间另一个角色恢复在线，第二次检查失败必须回滚。
        assertThrows(BizException.class, () -> service.change(Operation.EDIT, count(item, 5)));
        assertEquals(item, item(2, "101"));
    }

    private static void assertRevision(Statement sql, long expected) throws Exception {
        try (var row = sql.executeQuery("SELECT revision FROM bd_item_container_version WHERE store_type=1 AND store_owner=10")) {
            assertTrue(row.next());
            assertEquals(expected, row.getLong(1));
        }
    }

    private void raceForOneVersion() throws Exception {
        var old = item(2, "101");
        var barrier = new CyclicBarrier(6);
        try (var pool = Executors.newFixedThreadPool(6)) {
            var tasks = IntStream.range(10, 16).mapToObj(n -> pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                try {
                    service.change(Operation.EDIT, count(old, n));
                    return true;
                } catch (BizException conflict) {
                    return false;
                }
            })).toList();
            int successes = 0;
            for (var task : tasks) if (task.get(20, TimeUnit.SECONDS)) successes++;
            assertEquals(1, successes);
        }
        var updated = item(2, "101");
        assertNotEquals(old.revision(), updated.revision());
        assertEquals(old.expirationRaw(), updated.expirationRaw());
        assertThrows(BizException.class, () -> service.change(Operation.REMOVE, remove(old)));
        service.change(Operation.REMOVE, remove(updated));
        assertEquals(1, service.items(10, 2).items().size());
    }

    private void equipmentAndRemoval(Statement sql) throws Exception {
        var old = item(-1, "102");
        assertEquals(1, old.equipment().get("locked").intValue());
        assertEquals(3, old.equipment().get("pAtk").intValue());
        assertEquals(5, old.equipment().get("int").intValue());
        assertThrows(BizException.class, () -> service.change(Operation.EDIT, count(old, 2)));
        var stats = new HashMap<>(old.equipment());
        stats.remove("ringId");
        var update = new Change(10, "102", old.revision(), null, -1L, stats);
        stats.put("pAtk", 32768);
        assertThrows(BizException.class, () -> service.change(Operation.EQUIPMENT, update));
        stats.put("pAtk", 17);
        stats.put("int", 21);
        stats.put("starForce", 99);
        assertThrows(BizException.class, () -> service.change(Operation.EQUIPMENT, update));
        stats.remove("starForce");
        service.change(Operation.EQUIPMENT, update);
        var edited = item(-1, "102");
        assertEquals(17, edited.equipment().get("pAtk").intValue());
        assertEquals(21, edited.equipment().get("int").intValue());
        assertEquals(9, edited.flag());
        sql.execute("UPDATE inventoryequipment SET starForce=starForce+1 WHERE inventoryitemid=102");
        assertThrows(BizException.class, () -> service.change(Operation.REMOVE, remove(edited)));
        var refreshed = item(-1, "102");
        sql.execute("CREATE TRIGGER fail_inventory_delete BEFORE DELETE ON inventoryitems FOR EACH ROW " +
                "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='forced rollback'");
        var error = assertThrows(RuntimeException.class, () -> service.change(Operation.REMOVE, remove(refreshed)));
        assertFalse(error instanceof BizException);
        assertEquals(refreshed, item(-1, "102"));
        sql.execute("DROP TRIGGER fail_inventory_delete");
        service.change(Operation.REMOVE, remove(refreshed));
        assertTrue(service.items(10, -1).items().isEmpty());
        try (var rs = sql.executeQuery("SELECT COUNT(*) FROM inventoryequipment WHERE inventoryitemid=102")) {
            assertTrue(rs.next());
            assertEquals(0, rs.getInt(1));
        }
    }

    private Item item(int tab, String id) {
        return service.items(10, tab).items().stream().filter(item -> item.id().equals(id)).findFirst().orElseThrow();
    }

    private static Change count(Item item, int count) {
        return new Change(item.characterId(), item.id(), item.revision(), count, item.expiration(), null);
    }

    private static Change remove(Item item) {
        return new Change(item.characterId(), item.id(), item.revision(), null, null, null);
    }
}
