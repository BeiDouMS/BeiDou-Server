package org.gms.server.setitem;

import org.gms.dao.entity.SetItemDO;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.IntPredicate;

/** 两张索引整体发布。DB 记录（包括停用）始终优先，原生模板仅补空缺。 */
record SetCatalog(Map<Integer, Integer> items, Map<Integer, SetDefinition> definitions) {
    static SetCatalog read(List<SetItemDO> rows) throws IOException {
        return read(rows, id -> false);
    }

    static SetCatalog read(List<SetItemDO> rows, IntPredicate installedPet) throws IOException {
        Map<Integer, Integer> items = new HashMap<>();
        Map<Integer, SetDefinition> defs = new TreeMap<>();
        Set<Integer> reserved = new HashSet<>();
        // 重复归属按展示顺序选第一项。同权时保持较大的套装编号，避免 SELECT 顺序改变结算。
        var priority = Comparator.comparingInt((SetItemDO r) -> Objects.requireNonNullElse(r.getSortOrder(), 0))
                .thenComparing(SetItemDO::getSetId, Comparator.reverseOrder());
        for (SetItemDO row : rows.stream().filter(r -> r.getSetId() != null && r.getSetId() > 0).sorted(priority).toList()) {
            SetDefinition def = fromDatabase(row);
            defs.put(def.setId, def);
            reserved.addAll(def.itemIds);
            if (def.enabled) {
                def.itemIds.removeIf(id -> items.putIfAbsent(id, def.setId) != null);
                def.parts.keySet().retainAll(def.itemIds);
            }
        }
        readPets("pets.tsv", id -> true, items, defs, reserved);
        readPets("pet-expansion.tsv", installedPet, items, defs, reserved);
        return new SetCatalog(Map.copyOf(items), Collections.unmodifiableMap(defs));
    }

    private static void readPets(String file, IntPredicate installedPet, Map<Integer, Integer> items,
                                 Map<Integer, SetDefinition> defs, Set<Integer> reserved) throws IOException {
        try (var stream = SetCatalog.class.getResourceAsStream("/setitem282/" + file);
             var in = new BufferedReader(new InputStreamReader(Objects.requireNonNull(stream), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null;) {
                if (line.isBlank() || line.startsWith("#")) continue;
                SetDefinition def = petSet(line);
                // 仅为成员完全不同的旧服 102 留出兼容编号。停用、改组、同物品或新编号被占都不覆盖。
                if (def.setId == 102 && separateLegacy102(defs.get(102))) def.setId = 2820102;
                if (defs.containsKey(def.setId) || !Collections.disjoint(def.itemIds, reserved)) continue;
                // 整组模板齐备后才展示。部分部署时不留下无法召唤或缺名称的候选成员。
                if (!def.itemIds.stream().allMatch(installedPet::test)) continue;
                defs.put(def.setId, def);
                for (int id : def.itemIds) {
                    if (items.putIfAbsent(id, def.setId) != null) throw new IllegalArgumentException(line);
                }
            }
        }
    }

    private static SetDefinition fromDatabase(SetItemDO row) {
        SetDefinition def = new SetDefinition();
        def.setId = row.getSetId();
        def.setName = row.getSetName() == null ? "Set " + row.getSetId() : row.getSetName();
        def.completeCount = Objects.requireNonNullElse(row.getCompleteCount(), 0);
        def.enabled = row.getEnabled() == null || row.getEnabled() == 1;
        def.fromDb = true;
        if (row.getItemIds() != null) {
            for (String part : row.getItemIds().split(",")) {
                try {
                    int itemId = Integer.parseInt(part.trim());
                    if (itemId > 0) def.itemIds.add(itemId);
                } catch (NumberFormatException ignored) { }
            }
        }
        if (row.getTiersJson() != null && !row.getTiersJson().isBlank()) {
            SetTiersV2Parser.applyTiersJson(def, row.getTiersJson());
        }
        if (def.setId == 40 && def.completeCount == 3
                && def.itemIds.equals(Set.of(5000084, 5000089, 5000090, 5000091, 5000092, 5000093))) {
            // 独角兽系列有三对替代宠物，骑乘技能不当作常驻攻击加成。
            def.parts.put(5000084, 1);
            def.parts.put(5000089, 2);
            def.parts.put(5000090, 3);
            def.parts.put(5000091, 1);
            def.parts.put(5000092, 2);
            def.parts.put(5000093, 3);
        } else if (def.completeCount > 0 && def.itemIds.size() > def.completeCount
                && def.itemIds.stream().allMatch(id -> id / 1000000 == 1)) {
            // 老表只存扁平列表，只有部位数与完整件数完全吻合才合并替代品。
            for (int id : def.itemIds) {
                int slot = id / 10000;
                boolean main = slot >= 121 && slot <= 159 && slot != 134 && slot != 135;
                def.parts.put(id, main ? 121 : slot);
            }
            if (new HashSet<>(def.parts.values()).size() != def.completeCount) def.parts.clear();
        }
        return def;
    }

    private static boolean separateLegacy102(SetDefinition legacy) {
        return legacy != null && legacy.fromDb && legacy.enabled && legacy.completeCount == 3
                && legacy.itemIds.equals(Set.of(5000234, 5000235, 5000236));
    }

    private static SetDefinition petSet(String line) {
        String[] columns = line.split("\t", -1);
        if (columns.length < 5 || columns.length > 7) throw new IllegalArgumentException(line);
        SetDefinition def = new SetDefinition();
        def.setId = Integer.parseInt(columns[0]);
        def.setName = columns[1];
        // LunarPetBuff 的名单与对应套装相同。仅记来源，空 buffSkill 不产生第二份属性。
        def.lunarGroup = Integer.parseInt(columns[4]);
        for (String group : columns[2].split(";")) {
            int index = ++def.completeCount;
            String[] alternatives = group.split(",");
            for (String part : alternatives) {
                int id = Integer.parseInt(part);
                if (id / 10000 != 500 || !def.itemIds.add(id)) throw new IllegalArgumentException(line);
                if (alternatives.length > 1) def.parts.put(id, index);
            }
        }
        // 原生数据可只列一组候选宠物而有三档效果。保留档位，不把同一模板或替代组拆为多件。
        int possible = def.completeCount;
        if (columns.length >= 6) def.completeCount = Integer.parseInt(columns[5]);
        String[] skills = columns[3].split(",", -1);
        // 仅当后续档位缺失或互相矛盾时保留最后一个已知值。未知档记录来源技能，不猜测加成。
        boolean keep = columns.length == 7 && "keep".equals(columns[6]);
        int known = skills.length;
        while (known > 0 && skills[known - 1].endsWith(":?")) known--;
        if (def.completeCount < 1 || def.completeCount > 4 || skills.length > def.completeCount
                || skills.length > 3 || (columns.length == 7 && !keep)
                || keep != (Math.min(possible, 3) > known)) throw new IllegalArgumentException(line);
        def.exactTier = !keep;
        int previous = 0;
        for (int i = 0; i < skills.length; i++) {
            SetBonus tier = new SetBonus(i + 1);
            // 只取已核实的常驻属性，不教会角色 activeSkill 本身。
            String[] source = skills[i].split(":", -1);
            if (source.length != 2) throw new IllegalArgumentException(line);
            int skillId = Integer.parseInt(source[0]);
            if (skillId <= 0) throw new IllegalArgumentException(line);
            if (i >= known) continue;
            int total = Integer.parseInt(source[1]);
            tier.pad = tier.mad = keep ? total - previous : total;
            previous = total;
            if (tier.pad <= 0) throw new IllegalArgumentException(line);
            // 392/397/399 和 393/398/400 各自使用同一个一阶技能。跨套重复时只结一次。
            if (def.completeCount == 1 && (skillId == 80000305 || skillId == 80000306)) {
                def.sharedPetSkill = skillId;
            }
            def.tiers.put(tier.requiredCount, tier);
        }
        return def;
    }
}
