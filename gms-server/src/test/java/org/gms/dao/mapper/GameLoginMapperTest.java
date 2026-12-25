package org.gms.dao.mapper;

import org.apache.ibatis.executor.keygen.Jdbc3KeyGenerator;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.ParameterMapping;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class GameLoginMapperTest {
    private static final String NS = GameLoginMapper.class.getName() + ".";
    private final Configuration config = new Configuration();

    GameLoginMapperTest() {
        config.addMapper(GameLoginMapper.class);
    }

    private BoundSql query(String id, Map<String, ?> parameters) {
        return config.getMappedStatement(NS + id).getBoundSql(parameters);
    }

    @Test void everyOperationLoadsFromXmlAndRegistrationFillsTheKey() {
        for (var method : GameLoginMapper.class.getDeclaredMethods()) {
            assertTrue(config.hasStatement(NS + method.getName()), method.getName());
        }
        var register = config.getMappedStatement(NS + "register");
        assertInstanceOf(Jdbc3KeyGenerator.class, register.getKeyGenerator());
        assertArrayEquals(new String[]{"id"}, register.getKeyProperties());
        var deletion = query("deletion", Map.of());
        assertEquals(List.of("characterId", "id"), deletion.getParameterMappings().stream()
                .map(ParameterMapping::getProperty).toList());
        assertTrue(deletion.getSql().contains("c.accountid = ?"));
        assertTrue(deletion.getSql().contains("w.completionTime IS NULL"));
    }

    @Test void orphanCleanupAndTransitionClaimsAreConditional() {
        String normal = query("changeState", Map.of("orphan", false)).getSql();
        String orphan = query("changeState", Map.of("orphan", true)).getSql();
        assertFalse(normal.contains("AND loggedin = 1"));
        assertTrue(orphan.contains("AND loggedin = 1"));
        var transition = query("claimTransition", Map.of());
        assertTrue(transition.getSql().contains("SET loggedin = 2"));
        assertTrue(transition.getSql().contains("loggedin = 1 AND lastlogin <=> ?"));
        assertEquals(List.of("now", "id", "observed"),
                transition.getParameterMappings().stream().map(ParameterMapping::getProperty).toList());
    }

    @Test void macsAreBoundEvenWhenTheInputContainsPunctuation() {
        String value = "test,'sample'";
        var banned = query("bannedMac", Map.of("macs", Set.of(value, "two")));
        assertFalse(banned.getSql().contains(value));
        assertEquals(2, banned.getParameterMappings().size());
        assertTrue(query("bannedMac", Map.of("macs", Set.of())).getSql().contains("1 = 0"));
        var save = query("banMacs", Map.of("macs", List.of(value, "two"), "account", "42"));
        assertFalse(save.getSql().contains(value));
        assertEquals(4, save.getParameterMappings().size());
    }
}
