/*
    This file is part of the HeavenMS MapleStory Server
    Copyleft (L) 2016 - 2019 RonanLana

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as
    published by the Free Software Foundation version 3 as published by
    the Free Software Foundation. You may not use, modify or distribute
    this program under any other version of the GNU Affero General Public
    License.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/
package org.gms.net.server.coordinator.world;

import org.gms.client.Character;

import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * @author Ronan
 */
public class InviteCoordinator {

    public enum InviteResultType {
        ACCEPTED,
        DENIED,
        NOT_FOUND
    }

    public enum InviteType {
        //BUDDY, (not needed)
        FAMILY,
        FAMILY_SUMMON,
        MESSENGER,
        TRADE,
        PARTY,
        GUILD,
        ALLIANCE;

        private final ConcurrentHashMap<Integer, PendingInvite> invites = new ConcurrentHashMap<>();
    }

    // Publish all fields together. A reply and a timeout must claim the same
    // instance, even when another invitation reuses the sender and party id.
    private static final class PendingInvite {
        final Character from;
        final Object reference;
        final Object[] params;
        final Runnable onTimeout;
        final AtomicInteger ticks = new AtomicInteger();

        PendingInvite(Character from, Object reference, Object[] params, Runnable onTimeout) {
            this.from = from;
            this.reference = reference;
            this.params = params;
            this.onTimeout = onTimeout;
        }
    }

    // note: referenceFrom is a specific value that represents the "common association" created between the sender/recver parties
    public static boolean createInvite(InviteType type, Character from, Object referenceFrom, int targetCid, Object... params) {
        return type.invites.putIfAbsent(targetCid, new PendingInvite(from, referenceFrom, params, null)) == null;
    }

    public static boolean createTradeInvite(Character from, int targetCid, Runnable onTimeout) {
        PendingInvite invite = new PendingInvite(from, from.getId(), new Object[0], onTimeout);
        return InviteType.TRADE.invites.putIfAbsent(targetCid, invite) == null;
    }

    public static boolean createPartySearchInvite(Character leader, int partyId, int targetCid, Object settings, Runnable onTimeout) {
        PendingInvite invite = new PendingInvite(leader, partyId, new Object[]{settings}, onTimeout);
        return InviteType.PARTY.invites.putIfAbsent(targetCid, invite) == null;
    }

    public static boolean hasPartySearchInvite(int targetCid) {
        PendingInvite invite = InviteType.PARTY.invites.get(targetCid);
        return invite != null && invite.onTimeout != null;
    }

    public static boolean hasInvite(InviteType type, int targetCid) {
        return type.invites.containsKey(targetCid);
    }

    public static InviteResult answerInvite(InviteType type, int targetCid, Object referenceFrom, boolean answer) {
        PendingInvite invite = type.invites.get(targetCid);
        if (invite == null || !referenceFrom.equals(invite.reference) || !type.invites.remove(targetCid, invite)) {
            return new InviteResult(InviteResultType.NOT_FOUND, null, new Object[0]);
        }

        Character from = invite.from;
        if (from != null && !from.isLoggedInWorld()) {
            from = null;
        }
        return new InviteResult(answer ? InviteResultType.ACCEPTED : InviteResultType.DENIED, from, invite.params);
    }

    public static void removeInvite(InviteType type, int targetCid) {
        type.invites.remove(targetCid);
    }

    public static void removePlayerIncomingInvites(int cid) {
        for (InviteType it : InviteType.values()) {
            it.invites.remove(cid);
        }
    }

    public static void runTimeoutSchedule() {
        for (InviteType it : InviteType.values()) {
            for (Entry<Integer, PendingInvite> entry : it.invites.entrySet()) {
                PendingInvite invite = entry.getValue();
                // Keep the existing 30-second scheduler and expiry threshold.
                if (invite.ticks.getAndIncrement() > 5 && it.invites.remove(entry.getKey(), invite)
                        && invite.onTimeout != null) {
                    invite.onTimeout.run();
                }
            }
        }
    }

    public static class InviteResult {

        public final InviteResultType result;
        public final Character from;
        public final Object[] params;

        private InviteResult(InviteResultType result, Character from, Object[] params) {
            this.result = result;
            this.from = from;
            this.params = params;
        }
    }
}
