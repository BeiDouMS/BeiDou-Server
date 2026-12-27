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
package org.gms.client.command.commands.gm3;

import org.gms.client.Client;
import org.gms.client.command.Command;
import org.gms.server.events.gm.ChannelEvents;
import org.gms.util.I18nUtil;

public class StartEventCommand extends Command {
    {
        setDescription(I18nUtil.getMessage("StartEventCommand.message1"));
    }

    @Override
    public void execute(Client c, String[] params) {
        int capacity = 50;
        if (params != null && params.length > 0) {
            try {
                capacity = params.length == 1 ? Integer.parseInt(params[0]) : 0;
            } catch (NumberFormatException invalid) {
                capacity = 0;
            }
        }
        ChannelEvents.open(c, capacity);
    }
}
