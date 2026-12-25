package org.gms.service;

import org.gms.exception.BizException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ManagedScriptsTest {
    @Test void acceptsOnlyScriptPathsAndAnExactVersion(@TempDir Path root) {
        assertDoesNotThrow(() -> ManagedScripts.check(root, root.resolve("scripts-zh-CN/npc/1000.js")));
        for (String path : List.of("scripts/npc/readme.txt", "scripts/../config.yml", "scripts-test/q/1.js", "wz/test/1.js")) {
            assertThrows(BizException.class, () -> ManagedScripts.check(root, root.resolve(path)));
        }
        for (String name : List.of("../demo.js", "nested/name.js", "a:b.js", ".hidden.js", "plain")) {
            assertThrows(BizException.class, () -> ManagedScripts.validateName(name));
        }
        assertThrows(BizException.class, () -> ManagedScripts.checkVersion("", ""));
        assertThrows(BizException.class, () -> ManagedScripts.checkVersion("old", "new"));
        assertDoesNotThrow(() -> ManagedScripts.checkVersion("current", "current"));
    }
}
