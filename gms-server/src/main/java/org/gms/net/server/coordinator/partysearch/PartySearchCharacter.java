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
package org.gms.net.server.coordinator.partysearch;

import org.gms.client.Character;
import org.gms.net.server.coordinator.world.InviteCoordinator;
import org.gms.net.server.coordinator.world.InviteCoordinator.InviteType;

import java.lang.ref.WeakReference;

/**
 * @author Ronan
 */
public class PartySearchCharacter {

    private final WeakReference<Character> player;
    private final int level;
    private boolean queued;

    public PartySearchCharacter(Character chr) {
        player = new WeakReference(chr);
        level = chr.getLevel();
        queued = true;
    }

    @Override
    public String toString() {
        Character chr = player.get();
        return chr == null ? "[empty]" : chr.toString();
    }

    public Character callPlayer(int leaderid, int callerMapid) {
        Character chr = player.get();
        // An ordinary invitation has no search timeout callback. Leave this entry
        // queued until the pending invitation is resolved.
        if (chr == null || InviteCoordinator.hasInvite(InviteType.PARTY, chr.getId())
                || !PartySearchCoordinator.isInVicinity(callerMapid, chr.getMapId())) {
            return null;
        }

        if (chr.getDisabledPartySearchInvites().contains(leaderid)) {
            return null;
        }

        queued = false;
        if (chr.isLoggedInWorld() && chr.getParty() == null) {
            return chr;
        } else {
            return null;
        }
    }

    public Character getPlayer() {
        return player.get();
    }

    public int getLevel() {
        return level;
    }

    public boolean isQueued() {
        return queued;
    }

}
