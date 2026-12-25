/*
	This file is part of the OdinMS Maple Story Server
    Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
		       Matthias Butz <matze@odinms.de>
		       Jan Christian Meyer <vimes@odinms.de>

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
package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.SkillMacro;
import org.gms.client.autoban.AutobanFactory;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;

public final class SkillMacroHandler extends AbstractPacketHandler {

    @Override
    public final void handlePacket(InPacket p, Client c) {
        Character chr = c.getPlayer();
        if (chr == null || p.available() < 1) {
            return;
        }
        int num = p.readUnsignedByte();
        SkillMacro[] replacement = new SkillMacro[chr.getSkillMacros().length];
        if (num > replacement.length) {
            return;
        }

        for (int i = 0; i < num; i++) {
            // uint16 byte length + text in the configured charset + flag + three skill IDs.
            if (p.available() < 15) {
                return;
            }
            int start = p.getPosition();
            int nameBytes = p.readShort();
            if (nameBytes < 0 || nameBytes > p.available() - 13) {
                return;
            }
            p.seek(start);
            String name = p.readString();
            if (name.length() > 12) {
                AutobanFactory.PACKET_EDIT.alert(chr, "Invalid name length " + name + " (" + name.length() + ") for skill macro.");
                c.disconnect(false, false);
                return;
            }

            int shout = p.readByte();
            int skill1 = p.readInt();
            int skill2 = p.readInt();
            int skill3 = p.readInt();
            if ((shout != 0 && shout != 1) || skill1 < 0 || skill2 < 0 || skill3 < 0) {
                return;
            }
            if (!name.isEmpty() || shout != 0 || skill1 != 0 || skill2 != 0 || skill3 != 0) {
                replacement[i] = new SkillMacro(skill1, skill2, skill3, name, shout, i);
            }
        }

        // FlushToSvr sends a full table. A short prefix (including zero) clears its old tail.
        if (p.available() == 0) {
            chr.replaceMacros(replacement);
        }
    }
}
