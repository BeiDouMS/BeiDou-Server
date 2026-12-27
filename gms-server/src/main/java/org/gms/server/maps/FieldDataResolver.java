package org.gms.server.maps;

import org.gms.provider.Data;
import org.gms.provider.DataDirectoryEntry;
import org.gms.provider.DataProvider;
import java.util.TreeSet;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

/** 083 分区地图优先。链接只复用场景，返回地图、传送限制、进场脚本仍取入口自己的 info。 */
public final class FieldDataResolver {
    private FieldDataResolver() {}

    record Field(Data info, Data scene) {}

    /** 只保留编号。按编号逐张取场景，防止常驻数万个 XML 文档，重复编号由 resolve 统一裁定。 */
    public static Set<Integer> mapIds(DataDirectoryEntry root) {
        Set<Integer> ids = new TreeSet<>();
        collectIds(root, ids, 0);
        return ids;
    }

    private static void collectIds(DataDirectoryEntry root, Set<Integer> ids, int depth) {
        if (root == null) return;
        for (var f : root.getFiles()) {
            String name = f.getName();
            if (name.matches("[0-9]{9}[.]img")) ids.add(Integer.parseInt(name.substring(0, 9)));
        }
        if (depth == 2) return;
        for (var folder : root.getSubdirectories()) {
            if (depth == 0 ? "Map".equals(folder.getName()) : folder.getName().matches("Map[0-9]")) {
                collectIds(folder, ids, depth + 1);
            }
        }
    }

    public static Iterable<Data> life(DataProvider provider, int mapId) {
        return children(resolve(mapId, provider::getData).scene(), "life");
    }

    static Field resolve(int id, Function<String, Data> read) {
        Data original = null;
        Set<Integer> visited = new HashSet<>();
        for (int current = id; ; ) {
            if (current < 0 || current > 999999999 || !visited.add(current) || visited.size() > 8) {
                throw new IllegalStateException("Invalid map link from " + id + " to " + current);
            }
            String file = String.format(Locale.ROOT, "%09d.img", current);
            String path = "Map/Map" + file.charAt(0) + "/" + file;
            Data scene = read.apply(path);
            if (scene == null) scene = read.apply(file);
            if (scene == null) {
                throw new IllegalStateException("Map data missing for mapid=" + id + " name=" + path + " or " + file);
            }
            Data info = scene.getChildByPath("info");
            if (info == null) throw new IllegalStateException("Missing info in map " + current);
            if (original == null) original = info;
            String target = text(info.getChildByPath("link"));
            if (target.isEmpty()) target = text(scene.getChildByPath("link"));
            if (target.isEmpty()) return new Field(original, scene);
            if (!target.matches("[0-9]{1,9}")) {
                throw new IllegalStateException("Malformed map link in " + current + ": " + target);
            }
            int next = Integer.parseInt(target);
            if (next == current && children(scene, "foothold").iterator().hasNext()
                    && children(scene, "portal").iterator().hasNext()) return new Field(original, scene);
            current = next;
        }
    }

    public static String text(Data node) {
        Object value = node == null ? null : node.getData();
        return value == null ? "" : value.toString().trim();
    }

    static float decimal(Data node, float fallback) {
        if (node == null) return fallback;
        Object raw = node.getData();
        try {
            float value = raw instanceof Number n ? n.floatValue() : Float.parseFloat(String.valueOf(raw));
            return Float.isFinite(value) ? value : fallback;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    static Iterable<Data> children(Data parent, String name) {
        Data group = parent.getChildByPath(name);
        return group == null ? List.of() : group;
    }
}
