package org.gms.server.hunt;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;

import static org.gms.server.hunt.HuntRules.*;

/**
 * 独立于磁珠权限的第二道准入。工作目录 conf/hunt.properties 或 -Dmaple.hunt.policyFile。
 * 文件只读，每秒刷新。已配置后被删、读取失败或格式错误时关闭，不回退成全服可用。
 */
record HuntPolicy(boolean enabled, boolean fixed, boolean patrol, boolean gather, Set<Integer> maps,
                  Set<Integer> channels, Set<Integer> characters, Set<Integer> gatherMaps,
                  Set<Integer> gatherCharacters, int maxMinutes) {
    private static final Set<String> KEYS = Set.of("enabled", "fixed", "patrol", "gather",
            "maps", "channels", "characters", "gatherMaps", "gatherCharacters", "maxMinutes");
    private static final HuntPolicy DEFAULTS = parse(new Properties());
    private static final HuntPolicy OFF = new HuntPolicy(false, false, false, false,
            Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), 0);

    int authorize(int mode, int character, int channel, int map) {
        if (!enabled) return DISABLED;
        if (!characters.isEmpty() && !characters.contains(character)) return DENIED;
        if (mode != FIXED && mode != PATROL && mode != GATHER) return MODE;
        if ((mode == FIXED && !fixed) || (mode == PATROL && !patrol) || (mode == GATHER && !gather)) {
            return MODE;
        }
        if ((!channels.isEmpty() && !channels.contains(channel)) || (!maps.isEmpty() && !maps.contains(map))) {
            return MAP;
        }
        if (mode == GATHER) {
            if (!gatherCharacters.isEmpty() && !gatherCharacters.contains(character)) return DENIED;
            if (!gatherMaps.isEmpty() && !gatherMaps.contains(map)) return MAP;
        }
        return OK;
    }

    static final class Source {
        private final Path file;
        private boolean required;

        Source(Path file, boolean required) {
            this.file = file;
            this.required = required;
        }

        HuntPolicy read() {
            try {
                if (!required && Files.notExists(file)) return DEFAULTS;
                required = true;
                if (!Files.isRegularFile(file) || Files.size(file) > 65536) return OFF;
                try (Reader input = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    Properties p = new Properties();
                    p.load(input);
                    return p.isEmpty() ? OFF : parse(p);
                }
            } catch (IOException | IllegalArgumentException | SecurityException e) {
                return OFF;
            }
        }
    }

    static HuntPolicy parse(Properties p) {
        if (!KEYS.containsAll(p.stringPropertyNames())) return OFF;
        int max = Integer.parseInt(p.getProperty("maxMinutes", "0").trim());
        if (max < 0 || max > 1440) throw new IllegalArgumentException();
        return new HuntPolicy(flag(p, "enabled"), flag(p, "fixed"), flag(p, "patrol"), flag(p, "gather"),
                ids(p, "maps"), ids(p, "channels"), ids(p, "characters"), ids(p, "gatherMaps"),
                ids(p, "gatherCharacters"), max);
    }

    private static boolean flag(Properties p, String key) {
        String value = p.getProperty(key, "true").trim();
        if ("true".equalsIgnoreCase(value)) return true;
        if ("false".equalsIgnoreCase(value)) return false;
        throw new IllegalArgumentException();
    }

    // 空集合固定表示 *；空白值及非法条目均作配置错误，不能扩大为 *。
    private static Set<Integer> ids(Properties p, String key) {
        String value = p.getProperty(key, key.equals("gatherMaps") ? "104040000" : "*").trim();
        if (value.equals("*")) return Set.of();
        Set<Integer> ids = new HashSet<>();
        for (String part : value.split(",", -1)) {
            int id = Integer.parseInt(part.trim());
            if (id <= 0) throw new IllegalArgumentException();
            ids.add(id);
        }
        return Set.copyOf(ids);
    }
}
