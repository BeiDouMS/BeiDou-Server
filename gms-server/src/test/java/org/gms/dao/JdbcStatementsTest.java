package org.gms.dao;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class JdbcStatementsTest {
    @Test void everyLegacyCallHasAnXmlFragmentWithoutInitializingGameClasses() throws Exception {
        var root = Path.of("src/main/java");
        var call = Pattern.compile("JdbcStatements\\.sql\\((\\w+)\\.class, \"(\\w+)\"\\)");
        int checked = 0;
        try (var paths = Files.walk(root.resolve("org/gms"))) {
            for (var path : paths.filter(p -> p.toString().endsWith(".java")).toList()) {
                String className = root.relativize(path).toString()
                        .replace('\\', '.').replace('/', '.').replaceFirst("\\.java$", "");
                var matcher = call.matcher(Files.readString(path));
                while (matcher.find()) {
                    Class<?> owner = Class.forName(className, false, getClass().getClassLoader());
                    assertEquals(owner.getSimpleName(), matcher.group(1));
                    assertFalse(JdbcStatements.sql(owner, matcher.group(2)).isBlank(), matcher.group());
                    checked++;
                }
            }
        }
        assertTrue(checked > 0);
    }

    @Test void doesNotTrimWhitespaceOrSilentlyAcceptInvalidKeys() throws Exception {
        var owner = Class.forName("org.gms.service.mesomarket.MesoMarketStore", false, getClass().getClassLoader());
        assertTrue(JdbcStatements.sql(owner, "selectMatchPrefix").endsWith(" AND "));
        assertThrows(IllegalArgumentException.class, () -> JdbcStatements.sql(owner, "unknown"));
    }
}
