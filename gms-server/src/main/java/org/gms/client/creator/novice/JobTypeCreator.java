/*
 * 192 创角职业参数化 Creator（BeiDou s9）。
 *
 * 依据 197 CreateCharHandler.java:97-190：getDefault(jobType) 建角色 + level/map/stat
 * override + 指南道具。此处用 s9 的 CharacterFactoryRecipe 落地同等出生规格，
 * 职业/出生地图由 creator.JobType 表提供。外观（脸/发/肤/装/武器）直接沿用客户端
 * 192 包发来的 id，由 MakeCharInfoValidator + ItemConstants 白名单校验。
 */
package org.gms.client.creator.novice;

import org.gms.client.Client;
import org.gms.client.creator.CharacterFactory;
import org.gms.client.creator.CharacterFactoryRecipe;
import org.gms.client.creator.JobType;
import org.gms.client.inventory.InventoryType;
import org.gms.constants.id.ItemId;

/** 按 192 JobType 规格创建角色（出生等级/地图/职业由表驱动）。 */
public final class JobTypeCreator extends CharacterFactory {

    private JobTypeCreator() {}

    public static int createCharacter(Client c, String name, JobType type, int face, int hair,
                                      int skin, int top, int bottom, int shoes, int weapon, int gender) {
        CharacterFactoryRecipe recipe = new CharacterFactoryRecipe(type, top, bottom, shoes, weapon);

        // 197 对部分高等级职业给剩余 AP/SP（CreateCharHandler.java:110-159）：
        // 神之子 level100；品克缤/超能力者等 level10。s9 通过 recipe 的 AP 补正等价落地。
        if (type.getLevel() > 1) {
            recipe.setRemainingAp(45);
        }

        // 出生指南道具：与 5 个现有 novice Creator 一致，给新手指南（无职业专属道具时占位）。
        recipe.addStartingItem(ItemId.BEGINNERS_GUIDE, 1, InventoryType.ETC);

        return createNewCharacter(c, name, face, hair, skin, gender, recipe);
    }
}
