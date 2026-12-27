/*
    This file is part of the HeavenMS MapleStory Server, commands OdinMS-based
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

/*
   @Author: Arthur L - Refactored command content into modules
*/
package org.gms.client.command.commands.gm0;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.command.Command;
import org.gms.util.I18nUtil;

public class LeaveEventCommand extends Command {
    {
        setDescription(I18nUtil.getMessage("LeaveEventCommand.message1"));
    }

    @Override
    public void execute(Client c, String[] params) {
        Character player = c.getPlayer();
        if (player == null) return;
        var event = player.channelActivity();
        int destination = player.peekSavedLocation("EVENT");
        // saveLocationOnWarp 会给所有位置填默认值，不能仅凭 EVENT 非空就允许传送。
        if (!JoinEventCommand.ready(player) || c.getCM() != null || destination < 0 || destination == player.getMapId()
                || event == null || !event.includes(player.getMapId()) || !event.contains(player.getId())) {
            player.dropMessage(5, I18nUtil.getMessage("LeaveEventCommand.message2"));
            return;
        }
        player.changeMap(destination);
        if (player.getMapId() != destination) return;
        player.getSavedLocation("EVENT");
        player.exitChannelActivity(event);
        if (player.getOla() != null) {
            player.getOla().resetTimes();
            player.setOla(null);
        }
        if (player.getFitness() != null) {
            player.getFitness().resetTimes();
            player.setFitness(null);
        }
    }
}
