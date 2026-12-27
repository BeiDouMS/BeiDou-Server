package org.gms.server.setitem;

import java.util.TreeMap;
import java.util.TreeSet;
import java.util.Map;
import java.util.Set;

/** 套装定义（缓存对象），从 xy 分支照搬（无 combat.stat 依赖）。 */
public class SetDefinition {
    public int setId;
    public String setName = "";
    public int completeCount;
    public boolean enabled = true;
    /** DB 同号定义（包括停用项）覆盖内置数据。 */
    public boolean fromDb;
    public boolean exactTier;
    public int lunarGroup;
    int sharedPetSkill;
    // 与角色技能和属性分开存放。只在召唤部件数完全匹配时送出对应预览。
    final Map<Integer, Integer> ridePreview = new TreeMap<>();
    public final Map<Integer, Integer> parts = new TreeMap<>();

    int partOf(int itemId) {
        return parts.getOrDefault(itemId, itemId);
    }

    int requiredParts() {
        return completeCount > 0 ? completeCount : (int) itemIds.stream().map(this::partOf).distinct().count();
    }
    public final Set<Integer> itemIds = new TreeSet<>();
    public final Map<Integer, SetBonus> tiers = new TreeMap<>();
}
