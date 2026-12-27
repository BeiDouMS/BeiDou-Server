/*
 * CheckinCommand — @daily / @checkin opens the 28-day check-in window (state via DailyCheckinStore).
 */
package org.gms.client.command.commands.gm0;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.command.Command;
import org.gms.server.DailyCheckinRewards;
import org.gms.server.DailyCheckinStore;
import org.gms.util.PacketCreator;

public class CheckinCommand extends Command {
    {
        setDescription("Open the Daily Check-In window.");
    }

    @Override
    public void execute(Client c, String[] params) {
        final Character player = c.getPlayer();
        if (player == null) return;
        if (player.getLevel() < DailyCheckinRewards.MIN_LEVEL) {
            player.dropMessage(6, "Daily Check-In unlocks at Level " + DailyCheckinRewards.MIN_LEVEL + ".");
            return;
        }
        DailyCheckinStore.State st = DailyCheckinStore.get().get(player.getId());
        int claimable = st.claimableNow();
        int viewDay = claimable >= 1 ? claimable : st.day;
        c.sendPacket(PacketCreator.dailyCheckinSnapshot(viewDay, st.claimedMask, 0, true));
        if (claimable < 1) {
            long secs = st.cooldownSeconds();
            player.dropMessage(6, "Daily Check-In: next reward in " + (secs / 3600) + "h "
                    + ((secs % 3600) / 60) + "m.");
        }
    }
}
