package org.gms.service;

import org.gms.dao.RequiredFilter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mybatisflex.core.query.QueryWrapper;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.gms.client.Character;
import org.gms.dao.entity.GiftBagDO;
import org.gms.dao.mapper.GiftBagMapper;
import org.gms.dao.mapper.CdkBatchMapper;
import com.mybatisflex.core.query.QueryWrapper;
import org.gms.server.CashShop;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;

/**
 * 赞助礼包管理：绑定物品、兑换时间/永久、礼包作为 CDK 与赞助商店的统一奖励源。
 */
@Service
@Slf4j
@AllArgsConstructor
public class GiftBagService {
    private final GiftBagMapper bagMapper;
    private final CdkBatchMapper cdkBatchMapper;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public List<GiftBagDO> listBags() {
        return bagMapper.selectAll();
    }

    public GiftBagDO saveBag(GiftBagDO bag) {
        if (bag.getId() == null) {
            bag.setCreateTime(new Date());
            bag.setUpdateTime(new Date());
            bagMapper.insert(bag);
        } else {
            bag.setUpdateTime(new Date());
            bagMapper.update(bag);
        }
        return bag;
    }

    /** 被 CDK 批次引用时禁止删除，返回引用批次名供前端提示 */
    public java.util.List<String> referencedBatches(Long bagId) {
        java.util.List<org.gms.dao.entity.CdkBatchDO> batches = cdkBatchMapper.selectListByQuery(
                QueryWrapper.create().where(RequiredFilter.eq("gift_bag_id", bagId)));
        java.util.List<String> names = new java.util.ArrayList<>();
        for (org.gms.dao.entity.CdkBatchDO b : batches) {
            names.add(b.getBatchName() == null ? ("批次#" + b.getId()) : b.getBatchName());
        }
        return names;
    }

    /** 删除前置校验：被引用则拒绝，未引用才删 */
    public void deleteBag(Long id) {
        java.util.List<String> used = referencedBatches(id);
        if (!used.isEmpty()) {
            throw new IllegalStateException("该礼包已被 CDK 批次引用，无法删除：" + String.join("、", used));
        }
        bagMapper.deleteById(id);
    }

    public void toggle(Long id) {
        GiftBagDO b = bagMapper.selectOneById(id);
        if (b != null) {
            b.setEnabled(b.getEnabled() != null && b.getEnabled() == 1 ? 0 : 1);
            b.setUpdateTime(new Date());
            bagMapper.update(b);
        }
    }

    /** 校验礼包当前是否可兑换：永久=1；限时=2 且 now 在 [start,end] */
    public void checkExchangeable(Long bagId) {
        GiftBagDO b = bagMapper.selectOneById(bagId);
        if (b == null || b.getEnabled() == null || b.getEnabled() != 1) {
            throw new IllegalArgumentException("礼包不存在或已下架");
        }
        int mode = b.getExchangeMode() == null ? 1 : b.getExchangeMode();
        if (mode == 2) {
            Date now = new Date();
            if (b.getExchangeStart() != null && now.before(b.getExchangeStart())) {
                throw new IllegalArgumentException("礼包兑换尚未开始");
            }
            if (b.getExchangeEnd() != null && now.after(b.getExchangeEnd())) {
                throw new IllegalArgumentException("礼包兑换已过期");
            }
        }
    }

    /**
     * 严格包含校验：礼包兑换区间必须完全落在 CDK 兑换区间内。
     * - 不绑礼包(giftBagId<=0)：跳过
     * - 永久礼包(mode=1)：只能绑不限时 CDK
     * - 限时礼包(mode=2)：CDK 不限时→允许；双方限时→要求 cdkStart<=bagStart 且 bagEnd<=cdkEnd
     */
    public void validateBagWithinRange(Long bagId, Date cdkStart, Date cdkEnd) {
        if (bagId == null || bagId <= 0) return;
        GiftBagDO bag = bagMapper.selectOneById(bagId);
        if (bag == null) throw new IllegalStateException("绑定的礼包不存在：" + bagId);
        if (bag.getEnabled() == null || bag.getEnabled() != 1) {
            throw new IllegalStateException("绑定的礼包已下架：" + bag.getName());
        }
        int mode = bag.getExchangeMode() == null ? 1 : bag.getExchangeMode();
        boolean cdkLimited = cdkStart != null || cdkEnd != null;
        if (mode == 1) {
            if (cdkLimited) throw new IllegalStateException("永久礼包只能绑定不限时的CDK批次：" + bag.getName());
            return;
        }
        if (!cdkLimited) return; // CDK 不限时，礼包自身限时由 checkExchangeable 兜底
        if (cdkStart == null || cdkEnd == null) {
            throw new IllegalStateException("CDK需同时设置开始与结束时间才能绑定限时礼包");
        }
        if (bag.getExchangeStart() == null || bag.getExchangeEnd() == null) {
            throw new IllegalStateException("绑定的限时礼包未配置完整兑换区间：" + bag.getName());
        }
        if (bag.getExchangeStart().before(cdkStart) || bag.getExchangeEnd().after(cdkEnd)) {
            throw new IllegalStateException("礼包兑换区间不在CDK兑换区间内：" + bag.getName()
                    + " [" + bag.getExchangeStart() + " ~ " + bag.getExchangeEnd() + "]"
                    + " 需落在 CDK [" + cdkStart + " ~ " + cdkEnd + "]");
        }
    }

    /** 发放礼包奖励到角色（公共发奖实现，供 CDK/赞助商店/管理员补发复用） */
    public String grantBag(Long bagId, Character chr) {
        GiftBagDO b = bagMapper.selectOneById(bagId);
        if (b == null) throw new IllegalArgumentException("礼包不存在");
        return grantJson(b.getRewardJson(), chr);
    }

    public String grantJson(String json, Character chr) {
        if (json == null || json.isEmpty()) return "空礼包";
        StringBuilder sb = new StringBuilder();
        try {
            JsonNode root = objectMapper.readTree(json);
            int nx = root.path("nx").asInt(0), maple = root.path("maple").asInt(0), meso = root.path("meso").asInt(0);
            if (nx > 0) { chr.getCashShop().gainCash(CashShop.NX_CREDIT, nx); sb.append("点券×").append(nx).append(' '); }
            if (maple > 0) { chr.getCashShop().gainCash(CashShop.MAPLE_POINT, maple); sb.append("抵用×").append(maple).append(' '); }
            if (meso > 0) { chr.gainMeso(meso); sb.append("金币×").append(meso).append(' '); }
            JsonNode items = root.path("items");
            if (items.isArray()) {
                for (JsonNode it : items) {
                    int id = it.path("id").asInt(0);
                    short qty = (short) it.path("qty").asInt(1);
                    long period = it.path("period").asLong(0);
                    if (id <= 0) continue;
                    if (period > 0) org.gms.client.inventory.manipulator.InventoryManipulator.addById(
                            chr.getClient(), id, qty, System.currentTimeMillis() + period * 1000L);
                    else org.gms.client.inventory.manipulator.InventoryManipulator.addById(chr.getClient(), id, qty);
                    sb.append("道具").append(id).append('×').append(qty).append(' ');
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("礼包奖励发放失败：" + e.getMessage(), e);
        }
        log.info("礼包发放 角色={}({}) 结果={}", chr.getId(), chr.getName(), sb);
        return sb.length() == 0 ? "发放完成" : sb.toString();
    }
}
