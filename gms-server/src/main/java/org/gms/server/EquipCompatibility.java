package org.gms.server;

import org.gms.constants.inventory.ItemConstants;
import org.gms.provider.Data;
import org.gms.provider.DataProviderFactory;
import org.gms.provider.wz.WZFiles;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 装备兼容性位图（2026-12-02）— 按 Angel v83 CItemInfo::RegisterEquipItemInfo@0x5CAC3D 原生移植。
 *
 * 原生三个位图不是运行时从"玩家已装备列表"构造，而是注册期从 WZ 配置构造：
 * 挂在宿主道具模板上，描述"此宿主兼容哪些目标道具"。s9 按同公式从 Character.wz 懒加载预计算。
 *
 * 公式来源（IDA 汇编级实证，docs/_equip_bitmap_forensics_v83.md）：
 * - 坐骑/鞍：鞍(191xxxx) WZ 子节点=驯服怪id(190xxxx)，bit=mobId%100。
 * - 副手：副手贴(170xxxx) WZ 子节点=武器类型号，bit=WEAPON_TABLE 1-based 序号。
 * - 宠装：宠装(180xxxx) WZ 子节点=宠物id(500xxxx)，按完整编号匹配，避免高版本宠物尾号重复。
 */
public final class EquipCompatibility {
    private static final Logger log = LoggerFactory.getLogger(EquipCompatibility.class);

    /** 武器类型表（原生 dword_BD8618..BD8658，17 项，实测 dump）。 */
    private static final int[] WEAPON_TABLE = {30, 31, 32, 33, 37, 38, 40, 41, 42, 43, 44, 45, 46, 47, 48, 49, 39};

    private static final Map<Integer, Long> MOUNT_BM = new ConcurrentHashMap<>();
    private static final Map<Integer, Integer> STICK_BM = new ConcurrentHashMap<>();
    private static final Map<Integer, Set<Integer>> PET_IDS = new ConcurrentHashMap<>();

    private EquipCompatibility() {}

    /** 武器类型号 → 1-based bit index（对齐 sub_46D3DB@0x46d3db），不在表→0。 */
    private static int weaponBitIndex(int weaponType) {
        for (int i = 0; i < WEAPON_TABLE.length; i++)
            if (WEAPON_TABLE[i] == weaponType)
                return i + 1;
        return 0;
    }

    /** 道具id → 武器类型号（对齐 get_weapon_type@0x460AA0），非武器→0。 */
    private static int getWeaponType(int id) {
        if (id / 1000000 != 1) return 0;
        int t = id / 10000 % 100;
        if ((t >= 30 && t <= 33) || t == 37 || t == 38 || (t >= 40 && t <= 49))
            return t;
        return 0;
    }

    private static String imgName(int itemId) {
        return String.format("%08d", itemId); // 1912000 -> 01912000.img
    }

    /** 读 WZ 道具节点的子节点名（兼容目标id列表）并建位图。懒加载+缓存。 */
    private static long mountBitmap(int saddleId) {
        return MOUNT_BM.computeIfAbsent(saddleId, id -> {
            long bm = 0;
            try {
                // 2026-12-23 修复：XMLWZFile.getData(path) 按 path+".xml" 解析文件，
                // 原 getData("TamingMob") 对目录恒返回 null 导致坐骑/鞍位图全 0、永远穿不上。
                Data node = DataProviderFactory.getDataProvider(WZFiles.CHARACTER)
                        .getData("TamingMob/" + imgName(id) + ".img");
                if (node != null) {
                    for (Data child : node.getChildren()) {
                        int mobId = parseId(child.getName());
                        if (mobId / 10000 == 190) // 驯服怪 190xxxx
                            bm |= 1L << (mobId % 100);
                    }
                }
            } catch (Exception e) {
                log.warn("[EquipCompat] 坐骑位图构建失败 saddle={}: {}", id, e.toString());
            }
            return bm;
        });
    }

    private static int stickBitmap(int stickerId) {
        return STICK_BM.computeIfAbsent(stickerId, id -> {
            int bm = 0;
            try {
                Data node = DataProviderFactory.getDataProvider(WZFiles.CHARACTER)
                        .getData("Weapon/" + imgName(id) + ".img");
                if (node != null) {
                    for (Data child : node.getChildren()) {
                        int wt = parseId(child.getName());
                        int bit = weaponBitIndex(wt);
                        if (bit > 0)
                            bm |= 1 << bit;
                    }
                }
            } catch (Exception e) {
                log.warn("[EquipCompat] 副手位图构建失败 sticker={}: {}", id, e.toString());
            }
            return bm;
        });
    }

    private static Set<Integer> readPetIds(int petEquipId) {
        try {
            Data node = DataProviderFactory.getDataProvider(WZFiles.CHARACTER)
                    .getData("PetEquip/" + imgName(petEquipId) + ".img");
            if (node == null) return null;
            Set<Integer> ids = new HashSet<>();
            for (Data child : node.getChildren()) {
                int id = parseId(child.getName());
                if (id / 10000 == 500) ids.add(id);
            }
            return Set.copyOf(ids);
        } catch (Exception e) {
            log.warn("[EquipCompat] PetEquip/{}.img: {}", imgName(petEquipId), e.toString());
            return null; // 读取失败不得永久缓存成空匹配表。
        }
    }

    private static int parseId(String s) {
        try { return Integer.parseInt(s); } catch (Exception e) { return 0; }
    }

    // ==================== 运行时判定（供 canWearEquipment 调用） ====================

    /** 坐骑/鞍兼容（对齐 IsItemSuitedForTamingMob@0x4b1113）：宿主鞍191xxxx + 待穿驯服怪190xxxx + 位图命中。 */
    public static boolean isSaddleCompatible(int saddleId, int candidateTamedMobId) {
        if (saddleId / 10000 != 191 || candidateTamedMobId / 10000 != 190) return false;
        return ((mountBitmap(saddleId) >> (candidateTamedMobId % 100)) & 1L) != 0;
    }

    /** 副手/武器兼容（对齐 IsAbleToStickWithWeapon@0x46d39c）：宿主现金武器贴170xxxx + 待验证武器1xxxxxx + 位图命中。 */
    public static boolean isStickCompatible(int stickerId, int candidateWeaponId) {
        // 2026-12-23 修复：必须限定 170xxxx（原 /100000 == 17 误伤 1712xxx/1713xxx 神秘/真实徽章）。
        if (stickerId / 10000 != 170) return false;
        int wt = getWeaponType(candidateWeaponId);
        int bit = weaponBitIndex(wt);
        if (bit == 0) return false;
        return ((stickBitmap(stickerId) >> bit) & 1) != 0;
    }

    /** 宠装根节点下的完整 500xxxx 子项决定可用宠物，info 本身不授予通用资格。 */
    public static boolean isPetEquipCompatible(int petEquipId, int candidatePetId) {
        if (petEquipId / 10000 != 180 || petEquipId == 1802100 || candidatePetId / 10000 != 500) return false;
        Set<Integer> ids = PET_IDS.computeIfAbsent(petEquipId, EquipCompatibility::readPetIds);
        return ids != null && ids.contains(candidatePetId);
    }

    /** 以实际存储的现金槽为准，尤其不能把第二只宠物的 -133 当成角色口袋 -33。 */
    public static int petWearIndex(int itemId, int dst) {
        if (dst >= 0) return -1;
        int category = itemId / 10000;
        for (int i = 0; i < ItemConstants.PET_EQUIP_SLOTS.size(); i++) {
            var slots = ItemConstants.PET_EQUIP_SLOTS.get(i);
            int target = switch (category) {
                case 180 -> itemId == 1802100 ? slots.nameTag() : slots.equip();
                case 182 -> slots.nameTag();
                case 183 -> slots.chatBalloon();
                case 181 -> switch (itemId) {
                    case 1812000 -> slots.mesoMagnet();
                    case 1812001 -> slots.itemPouch();
                    case 1812002 -> i == 0 ? -124 : 0;
                    case 1812003 -> i == 0 ? -125 : 0;
                    case 1812004, 1812005, 1812006 -> (i == 0 ? -126 : i == 1 ? -135 : -143) - (itemId - 1812004);
                    case 1812007 -> slots.itemIgnore();
                    default -> 0;
                };
                default -> 0;
            };
            if (dst == target) return i;
        }
        return -1;
    }

    /** 调试/诊断：清空缓存（WZ 热更新场景）。 */
    public static void clearCache() {
        MOUNT_BM.clear(); STICK_BM.clear(); PET_IDS.clear();
    }
}
