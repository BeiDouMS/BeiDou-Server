package org.gms.client.inventory;

import org.gms.provider.Data;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.provider.DataTool;
import org.gms.provider.wz.WZFiles;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 高版本宠物的禁用项跟随宠物模板，换宠不能沿用旧宠物的穿戴权限。 */
public record PetTemplateRules(boolean noPetEquip, boolean noRevive) {
    private static final PetTemplateRules LEGACY = new PetTemplateRules(false, false);
    private static final Map<Integer, PetTemplateRules> RULES = new ConcurrentHashMap<>();

    public static PetTemplateRules forItem(int itemId) {
        if (itemId < 5001000 || itemId >= 5010000) return LEGACY;
        return RULES.computeIfAbsent(itemId, PetTemplateRules::load);
    }

    private static final class Templates {
        static final DataProvider ITEMS = DataProviderFactory.getDataProvider(WZFiles.ITEM);
    }

    private static PetTemplateRules load(int itemId) {
        Data pet = Templates.ITEMS.getData("Pet/" + itemId + ".img");
        if (pet == null) return LEGACY;
        return new PetTemplateRules(DataTool.getInt("info/noPetEquip", pet, 0) != 0,
                DataTool.getInt("info/noRevive", pet, 0) != 0);
    }
}
