package org.gms.client.inventory;

import org.gms.client.Character;
import org.gms.client.inventory.manipulator.DropCapacity;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.constants.inventory.ItemConstants;
import org.gms.util.PacketCreator;
import org.gms.util.Pair;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;

/** 暂存最终格快照。预检不修改背包，落位时重新确认来源，失败不发变更包。 */
public final class InventoryTransfer {
    private record Edit(Inventory inv, short slot, Item old, short count, Item next, boolean replace) {
        boolean valid() {
            return slot > 0 && slot <= inv.getSlotLimit() && inv.getItem(slot) == old
                    && (old == null || old.getQuantity() == count);
        }
    }

    private final List<Edit> edits = new ArrayList<>();

    public static Item copy(Item source) {
        Item next = source.copyForTransfer();
        if (next == null || next.getPetId() != source.getPetId()) return null;
        next.setGiftFrom(source.getGiftFrom());
        next.setSN(source.getSN());
        return next;
    }

    public static InventoryTransfer receive(List<DropCapacity.Placement> placements) {
        return receive(placements, false);
    }

    /** 面交入包时宠物已经在锁外生成并复核独立副本，不能在锁内再读库。 */
    public static InventoryTransfer receive(List<DropCapacity.Placement> placements, boolean preparedPets) {
        InventoryTransfer transfer = new InventoryTransfer();
        for (DropCapacity.Placement part : placements) {
            Item old = part.previous();
            Item next = null;
            if (part.source() != null) {
                next = preparedPets && part.source().getPetId() >= 0 && part.source() != old
                        ? part.source() : copy(part.source());
                if (next == null) return null;
                if (part.inventory().owner != null) {
                    ItemFactory.INVENTORY.receive(next, part.inventory().owner.getId());
                }
                next.setQuantity(part.quantity());
                next.setPosition(part.slot());
            }
            boolean replace = old != null && next != null && part.source() != old;
            transfer.edits.add(new Edit(part.inventory(), part.slot(), old, part.initial(), next, replace));
        }
        return transfer;
    }

    public static InventoryTransfer remove(Inventory inv, Item source, short quantity) {
        short count = source.getQuantity();
        if (quantity <= 0 || count < quantity) return null;
        Item remaining = null;
        if (quantity < count) {
            remaining = copy(source);
            if (remaining == null) return null;
            remaining.setQuantity((short) (count - quantity));
        }
        InventoryTransfer transfer = new InventoryTransfer();
        transfer.edits.add(new Edit(inv, source.getPosition(), source, count, remaining, false));
        return transfer;
    }

    /** 只在同一同步区内做内存操作。背包若正忙则放弃本次操作，不等待反序锁。 */
    public boolean apply(BooleanSupplier accept) {
        return withLocks(edits.stream().map(Edit::inv).toList(), () -> {
            if (!edits.stream().allMatch(Edit::valid) || !accept.getAsBoolean()) return false;
            for (Edit edit : edits) {
                if (edit.next == null) {
                    edit.inv.inventory.remove(edit.slot);
                } else if (edit.old == null || edit.replace) {
                    edit.inv.inventory.put(edit.slot, edit.next);
                } else {
                    edit.old.setQuantity(edit.next.getQuantity());
                }
            }
            return true;
        });
    }

    /** 面交预排与结算需要同时保护两人的源格和目标格，包括唯一装备检查。 */
    public static boolean withLocks(List<Inventory> bags, BooleanSupplier action) {
        List<Inventory> ordered = bags.stream().distinct()
                .sorted(Comparator.comparingInt(inv -> inv.getType().ordinal())).toList();
        int held = 0;
        try {
            for (Inventory inv : ordered) {
                if (!inv.lock.tryLock()) return false;
                held++;
            }
            return action.getAsBoolean();
        } finally {
            while (held > 0) ordered.get(--held).lock.unlock();
        }
    }

    /** 把领取结果投影到本次存档的临时列表，提交前不触碰玩家背包。 */
    public boolean project(List<Pair<Item, InventoryType>> saved) {
        return project(saved, false);
    }

    /** 面交投影包含整格移出。领取等原有调用仍然拒绝删除操作。 */
    public boolean projectExchange(List<Pair<Item, InventoryType>> saved) {
        return project(saved, true);
    }

    private boolean project(List<Pair<Item, InventoryType>> saved, boolean allowRemoval) {
        for (Edit edit : edits) {
            if ((!allowRemoval && edit.next == null) || !edit.valid()) return false;
            if (edit.old != null && !saved.removeIf(pair -> pair.getLeft() == edit.old)) return false;
            if (edit.next != null) saved.add(new Pair<>(edit.next, edit.inv.getType()));
        }
        return true;
    }

    public boolean valid() {
        return edits.stream().allMatch(Edit::valid);
    }

    public void notifyPlayer(Character chr) {
        boolean coupons = false;
        for (Edit edit : edits) {
            Item item = edit.next == null ? edit.old : edit.next;
            if (edit.replace) {
                coupons |= ItemConstants.isRateCoupon(edit.old.getItemId());
                chr.sendPacket(PacketCreator.modifyInventory(true, List.of(new ModifyInventory(3, edit.old))));
            }
            int mode = edit.next == null ? 3 : edit.old == null || edit.replace ? 0 : 1;
            if (mode == 0 && InventoryManipulator.isSandboxItem(item)) chr.setHasSandboxItem();
            coupons |= ItemConstants.isRateCoupon(item.getItemId());
            chr.sendPacket(PacketCreator.modifyInventory(true, List.of(new ModifyInventory(mode, item))));
        }
        if (coupons) chr.updateCouponRates();
    }
}
