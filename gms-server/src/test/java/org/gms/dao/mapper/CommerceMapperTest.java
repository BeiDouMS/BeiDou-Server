package org.gms.dao.mapper;

import org.apache.ibatis.executor.keygen.Jdbc3KeyGenerator;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.ParameterMapping;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CommerceMapperTest {
    private static final String NS = CommerceMapper.class.getName() + ".";
    private final Configuration config = new Configuration();

    CommerceMapperTest() {
        config.addMapper(CommerceMapper.class);
    }

    private BoundSql query(String id, Map<String, ?> parameters) {
        return config.getMappedStatement(NS + id).getBoundSql(parameters);
    }

    private static List<String> parameters(BoundSql query) {
        return query.getParameterMappings().stream().map(ParameterMapping::getProperty).toList();
    }

    @Test void mapperLoadsAllOperationsAndKeepsGeneratedIds() {
        for (var method : CommerceMapper.class.getDeclaredMethods()) {
            assertTrue(config.hasStatement(NS + method.getName()), method.getName());
        }
        var add = config.getMappedStatement(NS + "insertProduct");
        assertInstanceOf(Jdbc3KeyGenerator.class, add.getKeyGenerator());
        assertArrayEquals(new String[]{"id"}, add.getKeyProperties());
        assertTrue(query("lockProduct", Map.of()).getSql().endsWith("FOR UPDATE"));
        assertTrue(query("editProduct", Map.of()).getSql().contains("kind=? AND version=?"));
        assertTrue(query("products", Map.of()).getSql().contains("b.exchange_start < b.exchange_end"));
    }

    @Test void sameFiltersForPageAndTotalAndOptionalForAdministrators() {
        var args = Map.of("owner", 42, "cid", 7, "status", "DELIVERED", "no", "sample-id", "size", 10, "offset", 2);
        var list = query("trades", args);
        var total = query("count", args);
        assertEquals(List.of("owner", "cid", "status", "no", "size", "offset"), parameters(list));
        assertEquals(parameters(list).subList(0, 4), parameters(total));
        assertFalse(list.getSql().contains("sample-id"));
        assertTrue(list.getSql().contains("ORDER BY t.created_at DESC,t.order_no DESC LIMIT ? OFFSET ?"));
        assertFalse(query("count", Map.of()).getSql().contains("WHERE"));
        assertEquals(List.of("owner"), parameters(query("count", Map.of("owner", 42))));
    }

    @Test void preservesOrderOwnershipIdempotencyAndStatusGuards() {
        var lock = query("lock", Map.of());
        assertTrue(lock.getSql().endsWith("FOR UPDATE"));
        assertEquals(List.of("no", "owner", "owner"), parameters(lock));
        var replay = query("byKey", Map.of());
        assertFalse(replay.getSql().contains("FOR UPDATE"));
        assertEquals(List.of("owner", "key"), parameters(replay));
        assertTrue(replay.getSql().contains("t.account_id=? AND t.request_key=?"));
        var move = query("move", Map.of());
        assertTrue(move.getSql().contains("WHERE order_no=? AND status=?"));
        assertEquals(List.of("next", "reason", "trade.paymentRef", "trade.receivedBy", "trade.reviewedBy",
                "trade.orderNo", "trade.status"), parameters(move));
        var receipt = query("receipt", Map.of());
        assertTrue(receipt.getSql().startsWith("INSERT INTO portal_delivery"));
        assertFalse(receipt.getSql().contains("DUPLICATE"));
    }
}
