package org.gms.dao;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.executor.keygen.Jdbc3KeyGenerator;
import org.apache.ibatis.session.Configuration;
import org.gms.dao.mapper.persistence.MTSDataMapper;
import org.gms.dao.model.GeneratedId;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Parameter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class NativeServiceMapperTest {
    @Test void allServiceMappersBindRealXmlForBothBranches() throws Exception {
        var root = Path.of("src/main/java/org/gms");
        var config = new Configuration();
        int count = 0;
        try (var files = Files.list(root.resolve("dao/mapper/persistence"))) {
            for (var file : files.filter(p -> p.toString().endsWith("Mapper.java")).sorted().toList()) {
                String mapper = file.getFileName().toString().replace(".java", "");
                Class<?> type = Class.forName("org.gms.dao.mapper.persistence." + mapper, false, getClass().getClassLoader());
                Class<?> service = Class.forName("org.gms.service.persistence." + mapper.replace("Mapper", "Service"), false, getClass().getClassLoader());
                assertNotNull(service.getConstructor(type));
                config.addMapper(type);
                for (var method : type.getDeclaredMethods()) {
                    var statement = config.getMappedStatement(type.getName() + "." + method.getName());
                    for (boolean full : List.of(false, true)) {
                        Map<String,Object> parameters = new HashMap<>();
                        for (Parameter parameter : method.getParameters()) {
                            String key = parameter.getAnnotation(Param.class).value();
                            assertFalse(parameters.containsKey(key), statement.getId());
                            parameters.put(key, sample(parameter.getType(), full));
                        }
                        var sql = statement.getBoundSql(parameters);
                        if (method.getName().equals("createSchema") && !full) {
                            assertTrue(sql.getSql().isBlank(), "Reject empty schema identifiers");
                            parameters.put("schema", "invalid-name");
                            assertTrue(statement.getBoundSql(parameters).getSql().isBlank());
                            continue;
                        }
                        assertFalse(sql.getSql().isBlank(), statement.getId());
                        if (method.getName().equals("createSchema")) assertTrue(sql.getSql().contains("`sample`"));
                        if (statement.getSqlCommandType() != org.apache.ibatis.mapping.SqlCommandType.SELECT) {
                            assertFalse(sql.getSql().stripTrailing().endsWith(";"), statement.getId());
                        }
                        assertEquals(sql.getSql().chars().filter(c -> c == '?').count(),
                                sql.getParameterMappings().size(), statement.getId());
                        for (var binding : sql.getParameterMappings()) {
                            String key = binding.getProperty();
                            int dot = key.indexOf('.');
                            if (dot > 0 && !sql.hasAdditionalParameter(key)) {
                                Object argument = parameters.get(key.substring(0, dot));
                                assertNotNull(argument, () -> statement.getId() + " " + key);
                                var meta = config.newMetaObject(argument);
                                assertTrue(meta.hasGetter(key.substring(dot + 1)), () -> statement.getId() + " " + key);
                                meta.getValue(key.substring(dot + 1));
                            } else {
                                assertTrue(parameters.containsKey(key) || sql.hasAdditionalParameter(key),
                                        () -> statement.getId() + " " + key);
                            }
                        }
                        if (statement.getKeyGenerator() instanceof Jdbc3KeyGenerator) {
                            assertArrayEquals(new String[] {"generated.value"}, statement.getKeyProperties());
                            assertInstanceOf(GeneratedId.class, parameters.get("generated"));
                        }
                    }
                    count++;
                }
            }
        }
        assertTrue(count >= 300, "Missing mapper packages");
        assertFalse(Files.exists(root.resolve("dao/JdbcStatements.java")));
        try (var sources = Files.walk(root)) {
            for (Path file : sources.filter(p -> p.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file);
                assertFalse(source.contains("JdbcStatements.") || source.contains(".prepareStatement(")
                        || source.contains(".prepareCall("), file.toString());
            }
        }
    }

    private static Object sample(Class<?> type, boolean full) {
        if (type == MTSDataMapper.Listing.class) {
            return new MTSDataMapper.Listing(2, 2000000, 1, -1, full ? "giver" : "", 1,
                    200, full ? "owner" : "", "seller", "2026-12-31", 0);
        }
        if (type == List.class) return List.of(1L, 2L);
        if (type == GeneratedId.class) return new GeneratedId();
        if (type == String.class) return full ? "sample" : "";
        if (!full && !type.isPrimitive()) return null;
        if (type == Boolean.class || type == boolean.class) return full;
        if (type == Timestamp.class) return new Timestamp(0);
        return full ? 1 : 0;
    }
}
