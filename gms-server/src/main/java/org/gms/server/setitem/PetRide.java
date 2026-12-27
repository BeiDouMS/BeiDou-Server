package org.gms.server.setitem;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;

/**
 * 282 四组宠物骑乘。只有预览资格，不能授予技能、写入角色存档或添加常驻属性。
 * 件数取本次快照认可的部件，同一对独角兽最多贡献一件。
 */
enum PetRide {
    UNICORN(40, "獨角獸寵物組", Map.of(2, 80001037, 3, 80001039),
            Set.of(5000084, 5000089, 5000090, 5000091, 5000092, 5000093)),
    PIRATES(63, "卓越者 M.S.S.", Map.of(3, 80001124), Set.of(5000203, 5000204, 5000205)),
    HOUND(66, "煉獄之犬", Map.of(3, 80001131), Set.of(5000212, 5000213, 5000214)),
    VELLUM(252, "貝倫", Map.of(3, 80001260), Set.of(5000287, 5000288, 5000289));

    private final int id;
    private final String name;
    private final Map<Integer, Integer> skills;
    private final Set<Integer> members;

    PetRide(int id, String name, Map<Integer, Integer> skills, Set<Integer> members) {
        this.id = id;
        this.name = name;
        this.skills = skills;
        this.members = members;
    }

    private boolean matches(SetDefinition d) {
        return d.setId == id && d.completeCount == 3 && d.itemIds.equals(members);
    }

    static void groupUnicorns(SetDefinition d) {
        if (!UNICORN.matches(d)) return;
        d.parts.put(5000084, 1);
        d.parts.put(5000089, 2);
        d.parts.put(5000090, 3);
        d.parts.put(5000091, 1);
        d.parts.put(5000092, 2);
        d.parts.put(5000093, 3);
    }

    /** 运营表若省略、停用或修改了某档技能，不能从内置数据恢复它。 */
    static void readTier(SetDefinition d, int count, JSONObject tier) {
        d.ridePreview.remove(count);
        if (!(tier.get("activeSkills") instanceof JSONArray active) || active.size() != 1
                || !d.enabled || !d.tiers.get(count).tierEnabled) return;
        for (PetRide ride : values()) {
            if (!ride.matches(d) || !ride.skills.containsKey(count)) continue;
            if (!(active.get(0) instanceof JSONObject skill) || !Integer.valueOf(1).equals(skill.get("level"))
                    || (skill.containsKey("enabled") && !Boolean.TRUE.equals(skill.get("enabled")))) return;
            Integer expected = ride.skills.get(count);
            if (expected.equals(skill.get("skillId"))) d.ridePreview.put(count, expected);
        }
    }

    static void register(IntPredicate installed, Map<Integer, Integer> owners, Map<Integer, SetDefinition> sets,
                         Set<Integer> reserved) {
        for (PetRide ride : values()) {
            SetDefinition d = sets.get(ride.id);
            if (d != null) {
                // 运营记录可能在前序归属去重时失去成员。
                if (!d.ridePreview.isEmpty() && (!ride.matches(d) || !ride.members.stream().allMatch(installed::test))) {
                    d.ridePreview.clear();
                }
                continue;
            }
            if (!Collections.disjoint(ride.members, reserved) || !Collections.disjoint(ride.members, owners.keySet())
                    || !ride.members.stream().allMatch(installed::test)) continue;
            d = new SetDefinition();
            d.setId = ride.id;
            d.setName = ride.name;
            d.completeCount = 3;
            d.itemIds.addAll(ride.members);
            d.ridePreview.putAll(ride.skills);
            groupUnicorns(d);
            sets.put(d.setId, d);
            for (int item : d.itemIds) owners.put(item, d.setId);
        }
    }
}
