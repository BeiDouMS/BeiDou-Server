/*
	This file is part of the OdinMS Maple Story Server
    Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
		       Matthias Butz <matze@odinms.de>
		       Jan Christian Meyer <vimes@odinms.de>

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as
    published by the Free Software Foundation version 3 as published by
    the Free Software Foundation. You may not use, modify or distribute
    this program under any other version of the GNU Affero General Public
    License.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/
package org.gms.constants.inventory;

import org.gms.client.inventory.InventoryType;
import org.gms.config.GameConfig;
import org.gms.constants.id.ItemId;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * @author Jay Estrella
 * @author Ronan
 */
public final class ItemConstants {
    protected static Map<Integer, InventoryType> inventoryTypeCache = new HashMap<>();

    public final static short LOCK = 0x01;
    public final static short SPIKES = 0x02;
    public final static short KARMA_USE = 0x02;
    public final static short COLD = 0x04;
    public final static short UNTRADEABLE = 0x08;
    public final static short KARMA_EQP = 0x10;
    public final static short SANDBOX = 0x40;             // let 0x40 until it's proven something uses this
    public final static short PET_COME = 0x80;
    public final static short ACCOUNT_SHARING = 0x100;
    public final static short MERGE_UNTRADEABLE = 0x200;

    public final static Set<Integer> permanentItemids = new HashSet<>();

    static {
        // i ain't going to open one gigantic itemid cache just for 4 perma itemids, no way!
        for (int petItemId : ItemId.getPermaPets()) {
            permanentItemids.add(petItemId);
        }
    }

    public static int getFlagByInt(int type) {
        if (type == 128) {
            return PET_COME;
        } else if (type == 256) {
            return ACCOUNT_SHARING;
        }
        return 0;
    }

    public static boolean isThrowingStar(int itemId) {
        return itemId / 10000 == 207;
    }

    public static boolean isBullet(int itemId) {
        return itemId / 10000 == 233;
    }

    public static boolean isPotion(int itemId) {
        return itemId / 1000 == 2000;
    }

    public static boolean isFood(int itemId) {
        int useType = itemId / 1000;
        return useType == 2022 || useType == 2010 || useType == 2020;
    }

    public static boolean isConsumable(int itemId) {
        return isPotion(itemId) || isFood(itemId);
    }

    public static boolean isRechargeable(int itemId) {
        return isThrowingStar(itemId) || isBullet(itemId);
    }

    public static boolean isArrowForCrossBow(int itemId) {
        return itemId / 1000 == 2061;
    }

    public static boolean isArrowForBow(int itemId) {
        return itemId / 1000 == 2060;
    }

    public static boolean isArrow(int itemId) {
        return isArrowForBow(itemId) || isArrowForCrossBow(itemId);
    }

    public static boolean isPet(int itemId) {
        return itemId / 10000 == 500;
    }

    // ===== 2026-11-25 P0：机器人/心脏号段判定（197 逻辑参考；与 ItemInformationProvider 的 WZ 分类一致） =====
    /** 机器人道具号段 1662000~1669999（对齐 s9 ItemInformationProvider:229 的 Eqp/Android）。 */
    public static boolean isAndroid(int itemId) {
        return itemId >= 1662000 && itemId < 1670000;
    }

    /** 心脏道具号段 1672000~1679999（对齐 s9 ItemInformationProvider:232 的 Eqp/Heart）。s9 槽位 -61/-161。 */
    public static boolean isHeart(int itemId) {
        return itemId >= 1672000 && itemId < 1680000;
    }

    public static boolean isExpirablePet(int itemId) {
        return GameConfig.getServerBoolean("use_erase_pet_on_expiration") || itemId == ItemId.PET_SNAIL;
    }

    public static boolean isPermanentItem(int itemId) {
        return permanentItemids.contains(itemId);
    }

    public static boolean isNewYearCardEtc(int itemId) {
        return itemId / 10000 == 430;
    }

    public static boolean isNewYearCardUse(int itemId) {
        return itemId / 10000 == 216;
    }

    public static boolean isAccessory(int itemId) {
        return itemId >= 1110000 && itemId < 1140000;
    }

    public static boolean isTaming(int itemId) {
        int itemType = itemId / 1000;
        return itemType == 1902 || itemType == 1912;
    }

    public static boolean isTownScroll(int itemId) {
        return itemId >= 2030000 && itemId < ItemId.ANTI_BANISH_SCROLL;
    }

    public static boolean isAntibanishScroll(int itemId) {
        return itemId == ItemId.ANTI_BANISH_SCROLL;
    }

    // ===== 2026-12-21 高版本强化重构第二批：护盾卷轴与装备保护标记 =====
    /** 高版本保护卷 2531000：砸卷失败不销毁装备（贴到装备后记录 1 次保护）。 */
    public static final int PROTECTION_SCROLL = 2531000;
    /** 高版本安全盾卷 2532000：砸卷失败不扣升级槽，与白卷 2340000 同级保护。 */
    public static final int SAFETY_SHIELD_SCROLL = 2532000;
    /** 装备 flag 位：已贴保护卷（失败不销毁装备），一次砸卷后清除。 */
    public final static short SCROLL_PROTECTION = 0x400;
    /** 装备 flag 位：已贴白卷/安全盾卷（失败不扣升级槽），一次砸卷后清除。 */
    public final static short WHITE_SCROLL_PROTECTION = 0x800;
    /** 需要清除的护盾标记并集。 */
    public final static short SHIELD_PROTECTION_MASK = (short) (SCROLL_PROTECTION | WHITE_SCROLL_PROTECTION);

    /** 高版本保护卷 2531000（砸卷失败不销毁装备）。 */
    public static boolean isProtectionScroll(int scrollId) {
        return scrollId == PROTECTION_SCROLL;
    }

    /** 高版本安全盾卷 2532000（砸卷失败不扣升级槽，与白卷 2340000 同级）。 */
    public static boolean isSafetyShieldScroll(int scrollId) {
        return scrollId == SAFETY_SHIELD_SCROLL;
    }

    /** 是否属于贴到装备上的护盾卷轴（保护卷 / 安全盾卷）。 */
    public static boolean isShieldScroll(int scrollId) {
        return isProtectionScroll(scrollId) || isSafetyShieldScroll(scrollId);
    }

    /** 是否与白卷 2340000 同级（失败不扣升级槽）：白卷本体或安全盾卷。 */
    public static boolean isWhiteScrollEquivalent(int scrollId) {
        return scrollId == ItemId.WHITE_SCROLL || isSafetyShieldScroll(scrollId);
    }

    /** 护盾卷轴对应的装备 flag 位；非护盾卷返回 0。 */
    public static short shieldFlagOf(int scrollId) {
        if (isProtectionScroll(scrollId)) {
            return SCROLL_PROTECTION;
        }
        if (isSafetyShieldScroll(scrollId)) {
            return WHITE_SCROLL_PROTECTION;
        }
        return 0;
    }

    /** 装备是否带保护卷标记（失败不销毁装备）。 */
    public static boolean hasScrollProtection(short flag) {
        return (flag & SCROLL_PROTECTION) == SCROLL_PROTECTION;
    }

    /** 装备是否带白卷/安全盾卷保护标记（失败不扣升级槽）。 */
    public static boolean hasWhiteScrollProtection(short flag) {
        return (flag & WHITE_SCROLL_PROTECTION) == WHITE_SCROLL_PROTECTION;
    }

    public static boolean isCleanSlate(int scrollId) {
        return scrollId > 2048999 && scrollId < 2049004;
    }

    public static boolean isModifierScroll(int scrollId) {
        return scrollId == ItemId.SPIKES_SCROLL || scrollId == ItemId.COLD_PROTECTION_SCROLl;
    }

    public static boolean isFlagModifier(int scrollId, short flag) {
        if (scrollId == ItemId.COLD_PROTECTION_SCROLl && ((flag & ItemConstants.COLD) == ItemConstants.COLD)) {
            return true;
        }
        return scrollId == ItemId.SPIKES_SCROLL && ((flag & ItemConstants.SPIKES) == ItemConstants.SPIKES);
    }

    public static boolean isChaosScroll(int scrollId) {
        return scrollId >= 2049100 && scrollId <= 2049103;
    }

    public static boolean isRateCoupon(int itemId) {
        int itemType = itemId / 1000;
        return itemType == 5211 || itemType == 5360;
    }

    public static boolean isExpCoupon(int couponId) {
        return couponId / 1000 == 5211;
    }

    public static boolean isPartyItem(int itemId) {
        return itemId >= 2022430 && itemId <= 2022433 || itemId >= 2022160 && itemId <= 2022163;
    }

    public static boolean isHiredMerchant(int itemId) {
        return itemId / 10000 == 503;
    }

    public static boolean isPlayerShop(int itemId) {
        return itemId / 10000 == 514;
    }

    public static InventoryType getInventoryType(final int itemId) {
        if (inventoryTypeCache.containsKey(itemId)) {
            return inventoryTypeCache.get(itemId);
        }

        InventoryType ret = InventoryType.UNDEFINED;

        final byte type = (byte) (itemId / 1000000);
        if (type >= 1 && type <= 5) {
            ret = InventoryType.getByType(type);
        }

        inventoryTypeCache.put(itemId, ret);
        return ret;
    }

    public static boolean isMakerReagent(int itemId) {
        return itemId / 10000 == 425;
    }

    public static boolean isOverall(int itemId) {
        return itemId / 10000 == 105;
    }

    public static boolean isCashStore(int itemId) {
        int itemType = itemId / 10000;
        return itemType == 503 || itemType == 514;
    }

    public static boolean isMapleLife(int itemId) {
        int itemType = itemId / 10000;
        return itemType == 543 && itemId != 5430000;
    }

    /** 1352920..1352929 专用火药桶。其他 135 保持自身的副手规则。 */
    public static boolean isPowderKeg(int itemId) {
        return itemId / 10 == 135292;
    }

    public static boolean isDualBowgun(int itemId) {
        return itemId / 10000 == 152;
    }

    public static boolean isMagicArrow(int itemId) {
        return itemId >= 1352000 && itemId <= 1352013;
    }

    public static boolean isAncientBow(int itemId) {
        return itemId / 10000 == 159;
    }

    public static boolean isPathfinderRelic(int itemId) {
        return itemId >= 1353700 && itemId <= 1353707;
    }

    public static boolean isHandCannon(int itemId) {
        return itemId / 10000 == 153;
    }

    public static boolean isWeapon(int itemId) {
        // Treat both Zero stances consistently in enhancement, soul and combat checks.
        if (itemId / 10000 == 156 || itemId / 10000 == 157) return true;
        // 2026-11-20 全量同步：客户端 Weapon/ 含 121xxxx~129xxxx，原仅 1302000~1493000
        return (itemId >= 1210000 && itemId < 1300000)
                || (itemId >= 1302000 && itemId < 1493000)
                || isHandCannon(itemId) || isAncientBow(itemId) || isDualBowgun(itemId);
    }

    public static boolean isEquipment(int itemId) {
        return itemId < 2000000 && itemId != 0;
    }

    public static boolean isFishingChair(int itemId) {
        return itemId == ItemId.FISHING_CHAIR;
    }

    public static boolean isMedal(int itemId) {
        return itemId >= 1140000 && itemId < 1143000;
    }

    public static boolean isFace(int itemId) {
        int itemType = itemId / 10000;
        return itemType == 2 || itemType == 5;
    }

    public static boolean isHair(int itemId) {
        int itemType = itemId / 10000;
        return itemType == 3 || itemType == 4 || itemType == 6;
    }

    public static boolean isNewCharDefaultFace(int job, int gender, int faceId) {
        if (job == 0 || job == 1 || job == 3 || job == 4) {
            // 龙神/双刀创角复用冒险家默认脸
            return switch (gender) {
                case 0 -> faceId == 20000 || faceId == 20001 || faceId == 20002;
                case 1 -> faceId == 21000 || faceId == 21001 || faceId == 21002;
                default -> false;
            };
        } else if (job == 2) {
            return switch (gender) {
                case 0 -> faceId == 20100 || faceId == 20401 || faceId == 20402;
                case 1 -> faceId == 21700 || faceId == 21201 || faceId == 21002;
                default -> false;
            };
        } else {
            return false;
        }
    }

    public static boolean isNewCharDefaultHair(int gender, int hairId) {
        return switch (gender) {
            case 0 -> hairId == 30000 || hairId == 30020 || hairId == 30030;
            case 1 -> hairId == 31000 || hairId == 31040 || hairId == 31050;
            default -> false;
        };
    }

    public static boolean isNewCharDefaultHairColor(int hairColor) {
        return hairColor == 0 || hairColor == 2 || hairColor == 3 || hairColor == 7;
    }

    public static boolean isNewCharDefaultSkinColor(int skinColor) {
        return skinColor >= 0 && skinColor < 4;
    }

    public static boolean isNewCharDefaultTop(int job, int gender, int topId) {
        if (job == 0 || job == 1 || job == 3 || job == 4) {
            return switch (gender) {
                case 0 -> topId == 1040002 || topId == 1040006 || topId == 1040010;
                case 1 -> topId == 1041002 || topId == 1041006 || topId == 1041010 || topId == 1041011;
                default -> false;
            };
        } else if (job == 2) {
            return topId == 1042167;
        } else {
            return false;
        }
    }

    public static boolean isNewCharDefaultBottom(int job, int gender, int bottomId) {
        if (job == 0 || job == 1 || job == 3 || job == 4) {
            return switch (gender) {
                case 0 -> bottomId == 1060002 || bottomId == 1060006;
                case 1 -> bottomId == 1061002 || bottomId == 1061008;
                default -> false;
            };
        } else if (job == 2) {
            return bottomId == 1062115;
        } else {
            return false;
        }
    }

    public static boolean isNewCharDefaultShoes(int job, int shoesId) {
        if (job == 0 || job == 1 || job == 3 || job == 4) {
            return shoesId == 1072001 || shoesId == 1072005 || shoesId == 1072037 || shoesId == 1072038;
        } else if (job == 2) {
            return shoesId == 1072383;
        } else {
            return false;
        }
    }

    public static boolean isNewCharDefaultWeapon(int job, int weaponId) {
        if (job == 0 || job == 1) {
            return weaponId == 1302000 || weaponId == 1322005 || weaponId == 1312004;
        } else if (job == 2) {
            return weaponId == 1442079;
        } else if (job == 3) {
            // 龙神：短杖/长杖样例。精简 WZ 无 evan 专属武器池，客户端复用冒险家池
            // MakeCharInfo.img/Info/CharMale|CharFemale 的 {1302000,1322005,1312004}；
            // 并入这三个以兼容客户端实际发出的默认武器（原 1372005/1382000 保留）。
            return weaponId == 1372005 || weaponId == 1382000 || weaponId == 1302000
                    || weaponId == 1322005 || weaponId == 1312004;
        } else if (job == 4) {
            // 双刀：短刀（副手短刀/katara 进图后再装）。双刀出生 Job.BEGINNER，
            // MakeCharInfoValidator 走 charMale 池（武器白名单 {1302000,1322005,1312004}）
            // 做装备校验；若此处只认 1332000/1332001 会出现「CreateCharHandler 过但
            // validator 拒」的死锁。并入冒险家池武器使两端白名单有交集，解开死锁。
            return weaponId == 1332000 || weaponId == 1332001 || weaponId == 1302000
                    || weaponId == 1322005 || weaponId == 1312004;
        } else {
            return false;
        }
    }

    public static boolean notValidHairColor(int hairColor) {
        return hairColor > 7 || hairColor < 0;
    }

    // is_correct_bodypart
    public final static short Pet0Equip = -114;
    public final static short Pet1Equip = -130;
    public final static short Pet2Equip = -138;

    public final static short Pet0NameTag = -121;
    public final static short Pet1NameTag = -131;
    public final static short Pet2NameTag = -139;

    public final static short Pet0ChatBalloon = -129;
    public final static short Pet1ChatBalloon = -132;
    public final static short Pet2ChatBalloon = -140;

    // itemId = 1812000
    public final static short Pet0MesoMagnet = -123;
    public final static short Pet1MesoMagnet = -134;
    public final static short Pet2MesoMagnet = -142;

    // itemId = 1812001
    public final static short Pet0ItemPouch = -122;
    public final static short Pet1ItemPouch = -133;
    public final static short Pet2ItemPouch = -141;

    // itemId = 1812007
    public final static short Pet0ItemIgnore = -146;
    public final static short Pet1ItemIgnore = -147;
    public final static short Pet2ItemIgnore = -148;

    public static final List<PetEquipSlot> PET_EQUIP_SLOTS = Collections.unmodifiableList(Arrays.asList(
        new PetEquipSlot(Pet0Equip, Pet0NameTag, Pet0ChatBalloon, Pet0MesoMagnet, Pet0ItemPouch, Pet0ItemIgnore),
        new PetEquipSlot(Pet1Equip, Pet1NameTag, Pet1ChatBalloon, Pet1MesoMagnet, Pet1ItemPouch, Pet1ItemIgnore),
        new PetEquipSlot(Pet2Equip, Pet2NameTag, Pet2ChatBalloon, Pet2MesoMagnet, Pet2ItemPouch, Pet2ItemIgnore)
    ));

    public static final List<Short> PETS_NAME_TAG = Collections.unmodifiableList(Arrays.asList(Pet0NameTag, Pet1NameTag, Pet2NameTag));

    public static boolean isValidPetIndex(byte petIndex) {
        return petIndex >= 0 && petIndex < 3;
    }

    // ============================================================================
    // 2026-12-01 收纳背包用途分类（用户拍板：AUTO 按"用途"收集，不再按 InventoryType）
    //
    // 顶层设计：5 个 tab 文字保持 装备/消耗/设置/其他/特殊（与主背包一致，零 UI 回归），
    // 但"AUTO 收集"按道具用途判定，映射为：
    //   tab0 装备 → 不收（装备不进扩展背包）
    //   tab1 消耗 → 卷轴
    //   tab2 设置 → 椅子 + 坐骑
    //   tab3 其他 → 矿石（Maker 材料）
    //   tab4 特殊 → 现金道具
    //
    // 判据来源（全部本端现成，禁臆造 itemId 段）：
    //   · 卷轴：ItemId.WHITE_SCROLL(2340000) + ItemConstants 既有 isTownScroll(203xxxx)/isChaosScroll 等，
    //     统一用 203/204 段 + WHITE_SCROLL（对齐 README 原文档 isScrollBagAllowed：204 段 + 白卷）。
    //   · 椅子：ItemId.isChair(itemId)（ItemId.java:65-68，3010000..3011000）
    //     + 301 整类（README 要求 itemId/10000==301，本端 isChair 范围窄，故补整类）。
    //   · 坐骑：CashShopTaxonomy.isMountCatalogItem(itemId)（190/191/226 段，本端权威坐骑判据）。
    //   · 矿石：Maker 材料 ETC 段（402xxxx 矿石 / 4004xxx / 401xxxx / 425xxxx / 426xxxx，
    //     对齐 README 原文档 makerItemIds 集合的段）。
    //   · 现金：server.ItemInformationProvider.getInstance().isCash(itemId)（本端现成，type5 或 cash 标记）。
    // ============================================================================

    /** tab1 消耗 → 卷轴：204 段（含 Chaos/CleanSlate/Spikes）+ 203 城镇卷 + 白卷 2340000。 */
    public static boolean isScrollBagAllowed(int itemId) {
        int prefix = itemId / 10000;
        return prefix == 204 || prefix == 203 || itemId == ItemId.WHITE_SCROLL;
    }

    /** tab3 其他 → 矿石（Maker 材料 ETC）：402 段矿石 + 4004/401/425/426 Maker 段。 */
    public static boolean isOreBagAllowed(int itemId) {
        int prefix = itemId / 10000;
        int sub = itemId / 1000;
        return prefix == 402           // 402xxxx 各类矿石（原文档 makerItemIds 主体）
                || sub == 4004 || sub == 4005 || sub == 4007  // 原文档 4004xxx/4005xxx/4007xxx
                || prefix == 401       // 401xxxx 原矿/结晶
                || prefix == 425 || prefix == 426;            // 425xxxx/426xxxx 高级宝石
    }

    /** tab2 设置 → 椅子：ItemId.isChair + 301 整类（setup category 301）。 */
    public static boolean isChairBagAllowed(int itemId) {
        return itemId / 10000 == 301 || ItemId.isChair(itemId);
    }

    /** tab2 设置 → 坐骑：本端坐骑判据（CashShopTaxonomy 190/191/226 段，坐骑本体/鞍具/坐骑道具）。 */
    public static boolean isMountBagAllowed(int itemId) {
        return org.gms.server.cashshop.CashShopTaxonomy.isMountCatalogItem(itemId);
    }

    /** tab4 特殊 → 现金道具：本端 ItemInformationProvider.isCash（type5 或装备 cash 标记）。 */
    public static boolean isCashBagAllowed(int itemId) {
        return org.gms.server.ItemInformationProvider.getInstance().isCash(itemId);
    }
}
