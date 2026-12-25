package org.gms.service;

import org.gms.exception.BizException;
import org.gms.util.I18nUtil;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Set;

/** Keep the editor inside configured script roots, including on systems with directory junctions. */
public final class ManagedScripts {
    private static final Set<String> ROOTS = Set.of("scripts", "scripts-zh-CN");

    private ManagedScripts() {}

    public static void validateName(String name) {
        if (name == null || name.length() > 160 || !name.endsWith(".js") || name.startsWith(".")
                || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || name.indexOf(':') >= 0
                || name.chars().anyMatch(Character::isISOControl)) throw invalid();
    }

    static void check(Path base, Path path) {
        Path current = path.toAbsolutePath().normalize();
        if (!current.startsWith(base)) throw invalid();
        Path relative = base.relativize(current);
        if (relative.getNameCount() < 3 || !ROOTS.contains(relative.getName(0).toString())) throw invalid();
        validateName(current.getFileName().toString());
        rejectLinks(base, current);
    }

    static void rejectLinks(Path base, Path target) {
        try {
            if (!target.startsWith(base)) throw invalid();
            Path cursor = base;
            Path root = base.toRealPath();
            for (Path component : base.relativize(target)) {
                cursor = cursor.resolve(component);
                if (Files.exists(cursor, LinkOption.NOFOLLOW_LINKS) &&
                        (Files.isSymbolicLink(cursor) || !cursor.toRealPath().equals(root.resolve(base.relativize(cursor))))) {
                    throw invalid();
                }
            }
        } catch (IOException e) {
            throw invalid();
        }
    }

    static void checkVersion(String expected, String actual) {
        if (expected == null || expected.isBlank() || !expected.equals(actual)) {
            throw new BizException(I18nUtil.getExceptionMessage("adminweb.conflict"));
        }
    }

    private static BizException invalid() {
        return new BizException(I18nUtil.getExceptionMessage("adminweb.invalid"));
    }
}
