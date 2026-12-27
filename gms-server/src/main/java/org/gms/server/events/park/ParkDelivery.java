package org.gms.server.events.park;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Stat;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.manipulator.DropCapacity;
import org.gms.constants.game.ExpTable;
import org.gms.server.artisan.ArtisanBossMatch;
import org.gms.service.InventorySettlement;
import org.gms.util.Pair;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

import static org.gms.server.events.park.ParkCourse.LOBBY;

/**
 * The player's ordinary character save owns both the receipt and the item mutation.
 * No bag locks are held over JDBC. A stale projection is reloaded, never written back.
 */
public final class ParkDelivery implements InventorySettlement {
    private final Character player;
    private final Client session;
    private final long balance;
    private final InventoryTransfer transfer;
    private final ParkLedger.Ticket ticket;
    private final Item consumed;
    private boolean checked, written, applied;

    private ParkDelivery(Character player, InventoryTransfer transfer, ParkLedger.Ticket ticket, Item consumed) {
        this.player = player;
        session = player.getClient();
        balance = player.getMeso();
        this.transfer = transfer;
        this.ticket = ticket;
        this.consumed = consumed;
    }

    private static boolean active(Character p) {
        return p != null && p.getId() > 0 && p.getAccountId() > 0 && p.ownsTradeSession(p.getClient())
                && p.isLoggedInWorld() && p.isAlive() && !p.isChangingMaps() && p.getTrade() == null
                && p.channelActivity() == null && p.getEventInstance() == null && p.getPartyQuest() == null
                && p.getMap() != null && p.getMap().getEventInstance() == null
                && !ArtisanBossMatch.reserved(p);
    }

    static boolean lobby(Character p) {
        return active(p) && p.getMapId() == LOBBY && p.getMap().getId() == LOBBY
                && p.getClient().getChannelServer().getMapFactory().getMap(LOBBY) == p.getMap();
    }

    static String deliver(Character p, ParkLedger.Ticket ticket) {
        if (!lobby(p) || !ticket.valid() || ticket.member().account() != p.getAccountId()
                || ticket.member().player() != p.getId()) return "PARTY";
        var incoming = List.of(ParkGifts.stack(ticket.item(), ticket.quantity()));
        var transfer = plan(p, incoming, null);
        if (transfer == null) return "SPACE";
        return new ParkDelivery(p, transfer, ticket, null).save();
    }

    /** The item script supplies only the immutable id of its own box. */
    public static String open(Character p, int item) {
        if (p == null || !ParkGifts.ready(item)) return "BOX";
        synchronized (p) {
            if (!active(p)) return "PARTY";
            Item source = p.getInventory(InventoryType.USE).findById(item);
            if (source == null || source.getItemId() != item || !usable(source)) return "NONE";
            var transfer = plan(p, List.of(), source);
            if (transfer == null) return "SPACE";
            return new ParkDelivery(p, transfer, null, source).save();
        }
    }

    private static boolean usable(Item source) {
        return source.getQuantity() > 0 && source.getPosition() > 0 && source.getPetId() == -1
                && (source.getExpiration() == -1 || source.getExpiration() > System.currentTimeMillis());
    }

    private static InventoryTransfer plan(Character p, List<Item> incoming, Item source) {
        var use = p.getInventory(InventoryType.USE);
        var bags = List.of(use, p.getInventory(InventoryType.ETC));
        InventoryTransfer[] result = new InventoryTransfer[1];
        InventoryTransfer.withLocks(bags, () -> {
            if (source != null && (use.getItem(source.getPosition()) != source || !usable(source))) return false;
            var prizes = source == null ? incoming : ParkGifts.prepare(source.getItemId(), p.getLevel(),
                    possible -> DropCapacity.plan(p.getClient(), possible) != null, ThreadLocalRandom.current()::nextInt);
            if (prizes == null) return false;
            var plan = DropCapacity.plan(p.getClient(), prizes);
            if (plan == null) return false;
            var parts = new ArrayList<>(plan);
            if (source != null) {
                // A scriptable box may be untradeable. Consuming it is not a trade.
                int left = source.getQuantity() - 1;
                parts.add(new DropCapacity.Placement(use, source.getPosition(), source, left == 0 ? null : source,
                        (short) left));
            }
            result[0] = InventoryTransfer.receive(parts);
            return result[0] != null;
        });
        return result[0];
    }

    /** Grant the recorded tier exactly once. No combat multipliers apply to a clear. */
    static void progress(Character p, ParkLedger.Member member, Consumer<Runnable> afterCommit) {
        int cap = Math.min(p.getMaxClassLevel(), p.getMaxLevel());
        if (p.getLevel() >= cap || member.level() >= 300) return;
        if (member.level() < 275) {
            p.levelUp(false, afterCommit);
        } else {
            long total = Math.addExact(p.getExp(), member.bonus());
            p.setExp(total);
            if (total >= ExpTable.getExpNeededForLevel(p.getLevel())) p.levelUp(true, afterCommit);
            afterCommit.accept(() -> p.updateSingleStat(Stat.EXP, p.getExp()));
        }
    }

    private String save() {
        if (!matches(player)) return "BUSY";
        boolean changed = false;
        var afterCommit = new ArrayList<Runnable>();
        try {
            if (ticket != null) {
                // levelUp also adjusts AP, SP, HP, etc. Use the real Character and let its
                // synchronized save persist these changes with the conditional receipt.
                changed = ticket.member().level() < 300;
                progress(player, ticket.member(), afterCommit::add);
            }
            if (!player.saveInventory(this) || !applied) return "UNAVAILABLE";
            for (var action : afterCommit) {
                try {
                    action.run();
                } catch (RuntimeException ignored) {
                    // Already committed. A failed world notice cannot consume a second ticket.
                }
            }
            try {
                transfer.notifyPlayer(player);
            } catch (RuntimeException failure) {
                player.requireInventoryReload();
            }
            return "DELIVERED";
        } finally {
            if (player.requiresMerchantReload() || changed && !applied) {
                player.requireInventoryReload();
                session.closeSession();
            }
        }
    }

    @Override public long nextBalance() { return balance; }

    @Override public boolean matches(Character owner) {
        if (player != owner || !Thread.holdsLock(owner) || session != owner.getClient() || applied
                || balance < 0 || balance != owner.getMeso() || !transfer.valid()) return false;
        if (ticket != null)
            return lobby(owner) && owner.getAccountId() == ticket.member().account()
                    && owner.getId() == ticket.member().player();
        return active(owner) && usable(consumed)
                && owner.getInventory(InventoryType.USE).getItem(consumed.getPosition()) == consumed;
    }

    @Override public void beforeSave(Connection con) throws SQLException {
        if (checked || con.getAutoCommit() || !matches(player)) throw new SQLException();
        if (ticket != null && !ticket.equals(ParkLedger.pending(con, player.getAccountId(), player.getId(), true)))
            throw new SQLException();
        checked = true;
    }

    @Override public boolean project(List<Pair<Item, InventoryType>> saved) {
        return checked && !written && matches(player) && transfer.projectExchange(saved);
    }

    @Override public void write(Connection con, Character owner) throws SQLException {
        if (!checked || written || con.getAutoCommit() || !matches(owner)) throw new SQLException();
        if (ticket != null) ParkLedger.redeem(con, ticket);
        written = true;
    }

    @Override public boolean complete(Character owner) {
        // Character marks the in-memory wallet as awaiting reload until this succeeds.
        // ownsTradeSession would therefore always return false during this callback.
        if (!written || applied || player != owner || !Thread.holdsLock(owner)
                || session != owner.getClient() || balance != owner.getMeso()
                || !transfer.apply(() -> session.getPlayer() == owner)) return false;
        applied = true;
        return true;
    }
}
