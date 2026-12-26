package org.gms.client;

import org.gms.client.inventory.InventoryType;
import org.gms.server.TimerManager;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** Zero uses the MP gauge for Time Force. There is at most one queued tick per connected character. */
public final class ZeroTimeForce {
    private static final int GENERATOR = 101110205;
    // Older characters can have equipment MP above 100. Preserve the surplus and
    // let only the top 100 points of the gauge pay for Time Force skills.
    private static final Set<Character> PENDING = Collections.synchronizedSet(
            Collections.newSetFromMap(new WeakHashMap<>()));

    private ZeroTimeForce() {}

    public static boolean isBeta(Character owner) {
        if (owner.getJob() != Job.ZERO) return false;
        var sword = owner.getInventory(InventoryType.EQUIPPED).getItem((short) -11);
        return sword != null && sword.getItemId() / 10000 == 156;
    }

    static int cost(int id) {
        return switch (id) {
            case 400011015, 400011039 -> 50;
            case 400011098, 400011100 -> 10;
            case 400011134 -> 0;
            default -> -1;
        };
    }

    static int recovery(int level) {
        return level <= 0 ? 5 : 5 + 5 * (10 + level) / 100;
    }

    static int available(int mp, int ceiling) {
        return Math.min(100, Math.max(0, mp - Math.max(0, ceiling - 100)));
    }

    private static int ceiling(Character owner) {
        return owner.getCurrentMaxMp();
    }

    public static boolean canPay(Character owner, int id) {
        int cost = cost(id);
        if (cost < 0) return true;
        if (owner.getJob() != Job.ZERO) return false;
        ensureTick(owner);
        return available(owner.getMp(), ceiling(owner)) >= cost;
    }

    public static boolean spend(Character owner, int id) {
        int cost = cost(id);
        return cost < 0 || debit(owner, cost);
    }

    public static boolean spendFlashReturn(Character owner) {
        return debit(owner, 25);
    }

    private static boolean debit(Character owner, int amount) {
        if (owner.getJob() != Job.ZERO) return false;
        owner.effLock.lock();
        owner.statWlock.lock();
        try {
            if (available(owner.mp, ceiling(owner)) < amount) return false;
            if (amount > 0) owner.updateMp(owner.mp - amount);
        } finally {
            owner.statWlock.unlock();
            owner.effLock.unlock();
            ensureTick(owner);
        }
        return true;
    }

    private static void ensureTick(Character owner) {
        if (owner.getMp() >= ceiling(owner) || !owner.isLoggedInWorld()
                || !owner.isAlive() || !PENDING.add(owner)) return;
        TimerManager.getInstance().schedule(() -> tick(owner), 1000);
    }

    private static void tick(Character owner) {
        try {
            if (!owner.isLoggedInWorld() || !owner.isAlive() || owner.getJob() != Job.ZERO) return;
            int gain = recovery(owner.getSkillLevel(GENERATOR));
            owner.effLock.lock();
            owner.statWlock.lock();
            try {
                int cap = ceiling(owner);
                if (owner.mp < cap) owner.updateMp(Math.min(cap, owner.mp + gain));
            } finally {
                owner.statWlock.unlock();
                owner.effLock.unlock();
            }
        } finally {
            PENDING.remove(owner);
        }
        ensureTick(owner);
    }
}
