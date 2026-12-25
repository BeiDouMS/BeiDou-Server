package org.gms.management;

import org.gms.exception.BizException;
import org.gms.portal.commerce.CommerceDelivery;
import org.gms.util.I18nUtil;

/** 礼包与 CDK 共用门户发货的结构校验。物品模板和实际库存上限仍由发货端核实。 */
public final class GiftBagAdminRewards {
    private GiftBagAdminRewards() {}

    public static void checkDelivery(String json, boolean allowEmpty) {
        try {
            CommerceDelivery.validateDeliverable(json, allowEmpty);
        } catch (BizException invalid) {
            throw new BizException(I18nUtil.getExceptionMessage("adminweb.giftReward"));
        }
    }

    public static String normalize(String json, boolean allowEmpty) {
        if (allowEmpty && (json == null || json.isBlank())) return "{}";
        try {
            CommerceDelivery.validateRewardJson(json, allowEmpty);
            // 保留原始字节，编辑备注时不改变已上架商品核对的奖励摘要。
            return json;
        } catch (BizException invalid) {
            throw new BizException(I18nUtil.getExceptionMessage("adminweb.giftReward"));
        }
    }
}
