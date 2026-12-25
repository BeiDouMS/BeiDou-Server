package org.gms.management;

import org.apache.ibatis.executor.keygen.Jdbc3KeyGenerator;
import org.apache.ibatis.session.Configuration;
import org.gms.dao.mapper.AccountAdminMapper;
import org.gms.dao.mapper.CommandInfoMapper;
import org.gms.dao.mapper.ManagementAccessMapper;
import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class ManagementAccessMapperTest {
    @Test void commandAndAccountQueriesLoadAndKeepTheirRowLocks() {
        var config = new Configuration();
        for (Class<?> mapper : new Class<?>[]{AccountAdminMapper.class, CommandInfoMapper.class}) {
            config.addMapper(mapper);
            for (var method : mapper.getDeclaredMethods()) {
                var statement = config.getMappedStatement(mapper.getName() + "." + method.getName());
                var bound = statement.getBoundSql(Map.of("id", 7));
                assertFalse(bound.getParameterMappings().isEmpty(), statement.getId());
                if (method.getName().startsWith("lock"))
                    assertTrue(bound.getSql().strip().endsWith("FOR UPDATE"), statement.getId());
            }
        }
    }

    @Test void loadsXmlWithBoundFiltersAndGeneratedAttemptId() {
        Configuration config = new Configuration();
        config.addMapper(ManagementAccessMapper.class);
        String ns = ManagementAccessMapper.class.getName() + ".";
        for (var method : ManagementAccessMapper.class.getDeclaredMethods())
            assertTrue(config.hasStatement(ns + method.getName()), method.getName());
        var begin = config.getMappedStatement(ns + "beginAttempt");
        assertInstanceOf(Jdbc3KeyGenerator.class, begin.getKeyGenerator());
        assertArrayEquals(new String[]{"id"}, begin.getKeyProperties());
        for (var id : new String[]{"audit", "auditCount"}) {
            var query = config.getMappedStatement(ns + id).getBoundSql(Map.of("actor", "a'b", "before", 77L));
            assertTrue(query.getSql().contains("id < ?"));
            assertEquals("before", query.getParameterMappings().getFirst().getProperty());
            assertFalse(query.getSql().contains("a'b"));
            assertEquals(id.equals("audit"), query.getSql().contains("LIMIT ? OFFSET ?"));
        }
    }
}
