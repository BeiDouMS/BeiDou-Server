package org.gms.server.setitem;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.gms.dao.entity.SetItemDO;
import org.gms.util.I18nUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 部分旧导入以不同版本的编号关联名称和装备。只处理核实过的整组指纹。
 * 数据库仍决定是否启用及原成员的奖励。生成的补充行不写回数据库。
 */
final class EquipmentSetCorrections {
    static final int NATIVE_BASE = 830000;

    private EquipmentSetCorrections() { }

    private record Template(int setId, String name, int legacyCount, Set<Integer> legacy,
                            int parts, List<Integer> members, List<JSONObject> tiers) { }

    static List<SetItemDO> resolve(List<SetItemDO> rows) throws IOException {
        var occupied = new HashSet<Integer>();
        var byId = new HashMap<Integer, Integer>();
        var result = new ArrayList<>(rows);
        for (int i = 0; i < rows.size(); ++i) {
            SetItemDO row = rows.get(i);
            if (row.getSetId() == null) continue;
            byId.put(row.getSetId(), i);
            occupied.addAll(ids(row));
        }
        // 76 误包含了 79 的全部两件。两套均为历史成员时才拆开，排序不应改变归属。
        Integer duke = byId.get(76);
        Integer pair = byId.get(79);
        if (duke != null && pair != null
                && "公爵饰品套装".equals(rows.get(duke).getSetName())
                && "利益公爵饰品套装".equals(rows.get(pair).getSetName())
                && matches(rows.get(duke), 3, Set.of(1152081, 1152083, 1112714, 1112715, 1132143))
                && Objects.equals(rows.get(pair).getCompleteCount(), 2)
                && ids(rows.get(pair)).equals(Set.of(1112715, 1152083))) {
            SetItemDO separate = copy(rows.get(duke));
            separate.setItemIds("1152081,1112714,1132143");
            result.set(duke, separate);
        }
        try (var in = EquipmentSetCorrections.class.getResourceAsStream("/setitem083/equipment.json")) {
            String json = new String(Objects.requireNonNull(in).readAllBytes(), StandardCharsets.UTF_8);
            for (Template t : JSON.parseArray(json, Template.class)) {
                Integer index = byId.get(t.setId);
                if (index == null) continue;
                SetItemDO row = rows.get(index);
                if (!t.name.equals(row.getSetName()) || !matches(row, t.legacyCount, t.legacy)) continue;

                SetItemDO legacy = copy(row);
                legacy.setSetName(I18nUtil.getMessage(I18nUtil.LANGUAGE, "SetItem.legacy." + t.setId));
                // 同一组帽、套服、鞋、手套最多四件。旧 99 还有永远达不到的 5、6 件档。
                if (t.setId == 99 && legacy.getTiersJson() != null && !legacy.getTiersJson().isBlank()) {
                    JSONObject config = JSON.parseObject(legacy.getTiersJson());
                    if (config.getJSONArray("tiers") != null) {
                        config.getJSONArray("tiers").removeIf(tier -> tier instanceof JSONObject obj
                                && obj.getIntValue("count") > t.legacyCount);
                        legacy.setTiersJson(config.toJSONString());
                    }
                }
                result.set(index, legacy);
                int id = NATIVE_BASE + t.setId;
                if (byId.containsKey(id) || !Collections.disjoint(occupied, t.members)) continue;
                occupied.addAll(t.members);
                String csv = t.members.stream().map(String::valueOf).collect(Collectors.joining(","));
                String tiers = JSONObject.of("schemaVersion", 2, "tiers", t.tiers).toJSONString();
                result.add(SetItemDO.builder().setId(id).setName(t.name).completeCount(t.parts)
                        .itemIds(csv).enabled(1).tiersJson(tiers).build());
            }
        }
        return result;
    }

    private static boolean matches(SetItemDO row, int parts, Set<Integer> members) {
        return (row.getEnabled() == null || row.getEnabled() == 1)
                && Objects.equals(row.getCompleteCount(), parts) && members.equals(ids(row));
    }

    private static Set<Integer> ids(SetItemDO row) {
        var members = new HashSet<Integer>();
        if (row.getItemIds() != null) {
            for (String part : row.getItemIds().split(",")) {
                try {
                    members.add(Integer.parseInt(part.trim()));
                } catch (NumberFormatException ignored) {
                    // 与现有目录读取规则相同，跳过非数字条目。
                }
            }
        }
        return members;
    }

    private static SetItemDO copy(SetItemDO row) {
        return new SetItemDO(row.getId(), row.getSetId(), row.getSetName(), row.getCompleteCount(),
                row.getItemIds(), row.getEnabled(), row.getSortOrder(), row.getRemark(), row.getTiersJson(),
                row.getCreateTime(), row.getUpdateTime());
    }
}
