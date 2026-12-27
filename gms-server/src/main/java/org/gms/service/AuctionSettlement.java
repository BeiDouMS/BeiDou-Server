package org.gms.service;

import org.gms.client.Character;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.TradeOffer;
import org.gms.util.Pair;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** 拍卖写操作由角色存档提交。JDBC 阶段只保存预计结果，提交后检查原件再同步内存。 */
public final class AuctionSettlement implements InventorySettlement {
    @FunctionalInterface
    interface Write { void apply(Connection connection) throws SQLException; }

    private final Character owner;
    private final long wallet;
    private final long after;
    private final InventoryTransfer transfer;
    private final TradeOffer outgoing;
    private final Write operation;
    private boolean used;

    AuctionSettlement(Character owner, long delta, InventoryTransfer transfer, TradeOffer outgoing, Write operation) {
        this.owner = owner;
        this.wallet = owner.getMeso();
        this.after = Math.addExact(wallet, delta);
        this.transfer = transfer;
        this.outgoing = outgoing;
        this.operation = operation;
    }

    public long nextBalance() { return after; }

    public boolean matches(Character chr) {
        return !used && owner == chr && wallet >= 0 && after >= 0 && chr.getMeso() == wallet
                && (transfer == null || transfer.valid()) && (outgoing == null || outgoing.current());
    }

    public boolean project(List<Pair<Item, InventoryType>> saved) {
        if (!matches(owner)) return false;
        if (transfer == null) return true;
        if (outgoing == null) return transfer.project(saved);
        // 普通领取的 project 不支持删除整格。上架投影只替换原背包中报价的这一件。
        Item original = outgoing.inventory().getItem(outgoing.slot());
        if (original == null || !saved.removeIf(pair -> pair.getLeft() == original)) return false;
        int left = original.getQuantity() - outgoing.item().getQuantity();
        if (left < 0) return false;
        if (left > 0) {
            Item remainder = InventoryTransfer.copy(original);
            if (remainder == null) return false;
            remainder.setQuantity((short) left);
            saved.add(new Pair<>(remainder, outgoing.inventory().getType()));
        }
        return true;
    }

    public void write(Connection con, Character chr) throws SQLException {
        if (!matches(chr)) throw new SQLException("auction snapshot changed");
        operation.apply(con);
        if (!matches(chr)) throw new SQLException("auction inventory changed");
    }

    public boolean complete(Character chr) {
        if (!matches(chr) || transfer != null && !transfer.apply(() -> outgoing == null || outgoing.current())) return false;
        used = true;
        return true;
    }

    boolean submit() {
        if (!Thread.holdsLock(owner) || !matches(owner) || !owner.saveAuction(this)) return false;
        if (transfer != null) transfer.notifyPlayer(owner);
        if (after != wallet) owner.notifyEnhancementBalance();
        return true;
    }
}
