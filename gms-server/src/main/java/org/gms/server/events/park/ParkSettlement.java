package org.gms.server.events.park;

import org.gms.client.Character;
import org.gms.server.maps.MapleMap;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Boundary for a verified installation. No production implementation is registered
 * while the seven use items, first-entry hooks and account award contract are missing.
 * The ordinary NPC getEventCount is character-scoped and is NOT this ledger.
 */
public interface ParkSettlement {
    /** Confirm the actual map hooks and use-item handlers before offering a run. */
    boolean supports(int course);

    /**
     * Verify the complete spawn list, including the summoned boss, before entry.
     * All targets must exist synchronously and remain bound to this instance.
     * An entry hook that can still add, delay or replace targets is incompatible.
     */
    boolean waveReady(int course, int stage, MapleMap map);

    /** Require the authoritative hook's final state, including no outstanding scripted spawns. */
    boolean waveCleared(int course, int stage, MapleMap map);

    /** Read only. A failed lookup must not become a free attempt. */
    int completed(int account, LocalDate date);

    /** Revalidate quota and inventory and commit all recipients once by runId, or grant nothing. */
    boolean complete(Completion result);

    record Completion(UUID runId, int course, LocalDate day, int dailyLimit,
                      int rewardItem, int quantity, List<Character> roster) {
        public Completion {
            roster = List.copyOf(roster);
        }
    }
}
