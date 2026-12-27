package org.gms.client.inventory;

import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.gms.dao.entity.ItemStoreRow;
import org.gms.dao.mapper.ItemStoreMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AndroidAppearanceMapperTest {
    @Test
    void instanceAndListingMappingsReadAndWriteEachAppearanceWithoutASeparateSave() throws Exception {
        var config = new Configuration();
        String ns = ItemStoreMapper.class.getName();
        String resource = ns.replace('.', '/') + ".xml";
        try (var in = ItemStoreMapper.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in);
            new XMLMapperBuilder(in, config, resource, config.getSqlFragments()).parse();
        }
        var results = config.getResultMap(ns + ".item").getResultMappings();
        assertTrue(results.stream().anyMatch(m -> "android_appearance".equals(m.getColumn())
                && "androidAppearance".equals(m.getProperty())));

        var a = new ItemStoreRow();
        a.setInstanceId(91);
        a.setAndroidAppearance(0x010101);
        var b = new ItemStoreRow();
        b.setInstanceId(92);
        b.setAndroidAppearance(0);
        var params = Map.of("account", false, "merchant", false, "item", a, "rows", List.of(a, b));
        for (var name : List.of("load", "lockSnapshot", "loadEquipped", "findListing")) {
            var stmt = config.getMappedStatement(ns + "." + name);
            assertTrue(stmt.getBoundSql(params).getSql().contains("android_appearance"), name);
        }
        for (var name : List.of("insertEquipment", "insertListing", "holdListing")) {
            var stmt = config.getMappedStatement(ns + "." + name);
            var bound = stmt.getBoundSql(params);
            boolean listing = name.endsWith("Listing");
            assertTrue(bound.getSql().contains(listing ? "android_listing_appearance" : "android_appearance"), name);
            var values = bound.getParameterMappings().stream()
                    .filter(m -> m.getProperty().endsWith(".androidAppearance"))
                    .map(m -> m.getProperty().startsWith("item.") ? a.getAndroidAppearance()
                            : (Integer) bound.getAdditionalParameter(m.getProperty())).toList();
            assertEquals(listing ? List.of(0x010101) : List.of(0x010101, 0), values, name);
        }
        assertTrue(config.getMappedStatement(ns + ".bindInstances").getBoundSql(params)
                .getSql().contains("android_listing_appearance = 0"));
    }
}
