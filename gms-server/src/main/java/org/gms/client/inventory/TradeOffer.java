package org.gms.client.inventory;

import java.util.Objects;

/** 报价保留原物引用和展示副本。检查与提交必须在原背包锁内进行。 */
public final class TradeOffer {
    // 两页各 9 格，协议沿用从 1 开始的绝对格号，玩家背包栏位仍由各自背包控制。
    public static final int SLOT_COUNT = 18;

    public static boolean validTarget(int target) {
        return target >= 1 && target <= SLOT_COUNT;
    }

    private final Inventory inventory;
    private final Item source;
    private final short slot;
    private final short initial;
    private final Item quote;

    private TradeOffer(Inventory inventory, Item source, Item quote) {
        this.inventory = inventory;
        this.source = source;
        this.slot = source.getPosition();
        this.initial = source.getQuantity();
        this.quote = quote;
    }

    public static TradeOffer create(Inventory inventory, Item source, short amount, byte target) {
        if (source == null || source.getInventoryType() != inventory.getType() || !validTarget(target)
                || amount <= 0 || amount > source.getQuantity()) return null;
        Item quote = InventoryTransfer.copy(source);
        if (quote == null) return null;
        quote.setPosition(target);
        quote.setQuantity(amount);
        TradeOffer offer = new TradeOffer(inventory, source, quote);
        return offer.current() ? offer : null;
    }

    public Inventory inventory() { return inventory; }
    public short slot() { return slot; }
    public Item item() { return quote; }

    public boolean current() {
        if (slot < 1 || slot > inventory.getSlotLimit() || inventory.getItem(slot) != source
                || source.getPosition() != slot || source.getQuantity() != initial
                || quote.getQuantity() <= 0 || quote.getQuantity() > initial
                || source.hasUntradeableFlag() || source.getFlag() != quote.getFlag() || source.getSN() != quote.getSN()
                || !Objects.equals(source.getOwner(), quote.getOwner())
                || !Objects.equals(source.getGiftFrom(), quote.getGiftFrom())
                || source.getExpiration() != quote.getExpiration()
                || (source.getExpiration() != -1 && source.getExpiration() <= System.currentTimeMillis())) return false;
        if (source instanceof Equip equip) return quote instanceof Equip copy && equip.sameTradeStats(copy);
        return samePet(source, quote);
    }

    public static boolean samePet(Item source, Item quote) {
        if (source.getPetId() != quote.getPetId()) return false;
        if (source.getPetId() < 0) return true;
        Pet pet = source.getPet(), shown = quote.getPet();
        return pet != null && shown != null && !pet.isSummoned() && !shown.isSummoned()
                && pet.getUniqueId() == source.getPetId() && shown.getUniqueId() == source.getPetId()
                && Objects.equals(pet.getName(), shown.getName()) && pet.getLevel() == shown.getLevel()
                && pet.getTameness() == shown.getTameness() && pet.getFullness() == shown.getFullness()
                && pet.getPetAttribute() == shown.getPetAttribute();
    }
}
