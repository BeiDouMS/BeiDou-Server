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
import org.gms.constants.id.MapId;
import org.gms.server.events.gm.Event;
import org.gms.server.maps.FieldLimit;
import org.gms.util.I18nUtil;

public class JoinEventCommand extends Command {
    {
        setDescription(I18nUtil.getMessage("JoinEventCommand.message1"));
    }

    @Override
    public void execute(Client c, String[] params) {
        Character player = c.getPlayer();
        if (player == null) return;
        if (!ready(player) || c.getCM() != null || player.getMap().isEventMap()
                || FieldLimit.CANNOTMIGRATE.check(player.getMap().getFieldLimit())) {
            player.dropMessage(5, I18nUtil.getMessage("JoinEventCommand.message5"));
            return;
        }
        Event event = c.getChannelServer().getEvent();
        if (event == null) {
            player.dropMessage(5, I18nUtil.getMessage("JoinEventCommand.message4"));
            return;
        }
        if (player.channelActivity() != null || event.getMapId() == player.getMapId() || event.contains(player.getId())) {
            player.dropMessage(5, I18nUtil.getMessage("JoinEventCommand.message3"));
            return;
        }
        int remaining = event.reserve(player.getId());
        if (remaining < 0) {
            player.dropMessage(5, I18nUtil.getMessage("JoinEventCommand.message2"));
            return;
        }
        if (!player.enterChannelActivity(event)) {
            event.release(player.getId());
            return;
        }
        int team = player.getTeam();
        boolean saved = false;
        try {
            if (c.getChannelServer().getEvent() != event || !ready(player)) {
                player.dropMessage(5, I18nUtil.getMessage("JoinEventCommand.message4"));
                return;
            }
            player.saveLocation("EVENT");
            saved = true;
            if (event.getMapId() == MapId.EVENT_COCONUT_HARVEST || event.getMapId() == MapId.EVENT_SNOWBALL_ENTRANCE) {
                player.setTeam(remaining % 2);
            }
            player.changeMap(event.getMapId());
        } finally {
            if (!saved || !event.includes(player.getMapId())) {
                player.exitChannelActivity(event);
                if (saved) {
                    player.getSavedLocation("EVENT");
                    player.setTeam(team);
                }
            }
        }
    }

    static boolean ready(Character player) {
        return player != null && player.isLoggedInWorld() && player.isAlive() && !player.isChangingMaps()
                && player.getMap() != null && player.getTrade() == null && player.getEventInstance() == null;
    }
}
