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

/** 两张索引整体发布。DB 记录（包括停用）始终优先，原生模板仅补空缺。 */
record SetCatalog(Map<Integer, Integer> items, Map<Integer, SetDefinition> definitions) {
    static SetCatalog read(List<SetItemDO> rows) throws IOException {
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
        try (var stream = SetCatalog.class.getResourceAsStream("/setitem282/pets.tsv");
             var in = new BufferedReader(new InputStreamReader(Objects.requireNonNull(stream), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null;) {
                if (line.isBlank() || line.startsWith("#")) continue;
                SetDefinition def = petSet(line);
                if (defs.containsKey(def.setId) || !Collections.disjoint(def.itemIds, reserved)) continue;
                defs.put(def.setId, def);
                for (int id : def.itemIds) {
                    if (items.putIfAbsent(id, def.setId) != null) throw new IllegalArgumentException(line);
                }
            }
        }
        return new SetCatalog(Map.copyOf(items), Collections.unmodifiableMap(defs));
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

    private static SetDefinition petSet(String line) {
        String[] columns = line.split("\t");
        SetDefinition def = new SetDefinition();
        def.setId = Integer.parseInt(columns[0]);
        def.setName = columns[1];
        def.exactTier = true;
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
        String[] skills = columns[3].split(",");
        if (skills.length != def.completeCount || skills.length > 3) throw new IllegalArgumentException(line);
        for (int i = 0; i < skills.length; i++) {
            SetBonus tier = new SetBonus(i + 1);
            // activeSkill 编号用于溯源，不授予技能或叠加低档。
            tier.pad = tier.mad = Integer.parseInt(skills[i].split(":")[1]);
            if (tier.pad <= 0) throw new IllegalArgumentException(line);
            def.tiers.put(tier.requiredCount, tier);
        }
        return def;
    }
}
