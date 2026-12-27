package org.gms.client.inventory;

import org.gms.client.Character;
import org.gms.constants.inventory.ItemConstants;

import static java.util.concurrent.TimeUnit.DAYS;

/** 生命之水与宠物同属现金栏。按当前库存结算，成功后再刷新两个槽。 */
public final class PetRevival {
    private static final int WATER = 5180000;

    private PetRevival() {}

    public static boolean revive(Character owner, Pet selected) {
        if (owner == null) return false;
        Result result = commit(owner.getInventory(InventoryType.CASH), selected);
        if (result == null) return false;
        result.cost().notifyPlayer(owner);
        owner.forceUpdateItem(result.target());
        return true;
    }

    record Result(Item target, InventoryTransfer cost) {}

    static Result commit(Inventory cash, Pet selected) {
        if (cash == null || cash.getType() != InventoryType.CASH || selected == null) return null;
        // getUniqueId 持宠物对象锁，模板可能需要读盘。两者都在取得背包锁之前完成。
        int uid = selected.getUniqueId();
        int id = selected.getItemId();
        if (uid <= 0 || !ItemConstants.isPet(id) || PetTemplateRules.forItem(id).noRevive()) return null;
        if (!cash.lock.tryLock()) return null;
        try {
            long now = System.currentTimeMillis();
            short slot = selected.getPosition();
            Item target = cash.getItem(slot);
            // 旧端将到期玩偶的 expiration 置为 -1，已召唤和永久宠物均不可续期。
            if (slot <= 0 || target == null || target.getPet() != selected || selected.isSummoned()
                    || target.getItemId() != id || target.getPetId() != uid || target.getPosition() != slot
                    || target.getExpiration() >= now || target.getQuantity() != 1
                    || (target.getFlag() & ItemConstants.LOCK) != 0) return null;
            for (Item water : cash.list()) {
                if (water.getItemId() != WATER || water.getPetId() != -1 || water.getQuantity() <= 0
                        || (water.getFlag() & ItemConstants.LOCK) != 0
                        || (water.getExpiration() != -1 && water.getExpiration() <= now)) continue;
                InventoryTransfer cost = InventoryTransfer.remove(cash, water, (short) 1);
                if (cost == null) return null;
                long previous = target.getExpiration();
                boolean paid = false;
                try {
                    // apply 在同一重入锁中复核原格、实物和数量，只有回调成功才会扣一份。
                    paid = cost.apply(() -> {
                        target.setExpiration(now + DAYS.toMillis(90));
                        return target.getExpiration() > now;
                    });
                    return paid ? new Result(target, cost) : null;
                } finally {
                    if (!paid && target.getExpiration() != previous) target.setExpiration(previous);
                }
            }
            return null;
        } finally {
            cash.lock.unlock();
        }
    }
}
