package org.gms.dao;

import org.apache.ibatis.executor.keygen.Jdbc3KeyGenerator;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.session.Configuration;
import org.gms.dao.mapper.*;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class XmlMapperContractTest {
    private static final List<Class<?>> MAPPERS = List.of(
            AccountsMapper.class, CharactersMapper.class, ArtisanValueMapper.class, CdkAdminMapper.class,
            CommerceDailyMapper.class, CommerceGameMapper.class, ExtendValueMapper.class, GameConfigMapper.class,
            GiftBagAdminMapper.class, InventoryAdminMapper.class, NxcodeItemsMapper.class, NxcodeMapper.class,
            NxcouponsMapper.class, PartyQuestMapper.class, PlayerGrantMapper.class, PortalContentMapper.class,
            PortalPlayerMapper.class, SideMenuMapper.class, XyCashShopItemMapper.class);

    private static final Map<String,String> KEYS = Map.of("GiftBagAdminMapper.create", "bag.id",
            "CdkAdminMapper.add", "id", "PortalContentMapper.create", "id", "CommerceGameMapper.parcel", "id");

    private static Class<?> rowType(Method m) {
        Type type = m.getGenericReturnType();
        if (type instanceof ParameterizedType list && list.getRawType() == List.class)
            type = list.getActualTypeArguments()[0];
        if (type instanceof ParameterizedType map) type = map.getRawType();
        if (type == int.class) return Integer.class;
        if (type == long.class) return Long.class;
        if (type == boolean.class) return Boolean.class;
        return (Class<?>) type;
    }

    @Test void mappedSelectTypesAndGeneratedKeysArePreserved() {
        Configuration config = new Configuration();
        MAPPERS.forEach(config::addMapper);
        int count = 0;
        for (var mapper : MAPPERS) {
            for (var method : mapper.getDeclaredMethods()) {
                if (!Modifier.isAbstract(method.getModifiers())) continue;
                String key = mapper.getSimpleName() + "." + method.getName();
                var statement = config.getMappedStatement(mapper.getName() + "." + method.getName());
                assertTrue(statement.getResource().endsWith(".xml"), key);
                if (statement.getSqlCommandType().name().equals("SELECT"))
                    assertEquals(rowType(method), statement.getResultMaps().getFirst().getType(), key);
                if (KEYS.containsKey(key)) {
                    assertInstanceOf(Jdbc3KeyGenerator.class, statement.getKeyGenerator(), key);
                    assertArrayEquals(new String[]{KEYS.get(key)}, statement.getKeyProperties());
                }
                if (key.equals("CommerceGameMapper.parcel")) assertArrayEquals(new String[]{"PackageId"}, statement.getKeyColumns());
                if (key.equals("CdkAdminMapper.codes")) assertFalse(statement.isUseCache());
                count++;
            }
        }
        assertTrue(count >= 112);
    }

    @Test void variableFiltersAndBatchesUseBoundParameters() {
        Configuration config = new Configuration();
        config.addMapper(InventoryAdminMapper.class);
        var statement = config.getMappedStatement(InventoryAdminMapper.class.getName() + ".search");
        var plain = statement.getBoundSql(Map.of("name", ""));
        assertEquals(2, plain.getParameterMappings().size());
        var filtered = statement.getBoundSql(Map.of("name", "O'Neil", "cid", 1));
        assertFalse(filtered.getSql().contains("O'Neil"));
        assertEquals(4, filtered.getParameterMappings().size());
        var batch = config.getMappedStatement(InventoryAdminMapper.class.getName() + ".members");
        BoundSql bound = batch.getBoundSql(Map.of("owners", List.of(42, 43, 44)));
        assertEquals(3, bound.getParameterMappings().size());
    }
}
