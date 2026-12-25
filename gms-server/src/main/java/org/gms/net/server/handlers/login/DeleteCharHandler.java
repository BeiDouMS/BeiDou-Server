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
package org.gms.net.server.handlers.login;

import org.gms.client.Client;
import org.gms.client.Family;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.GameLoginMapper;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.net.server.Server;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.util.DatabaseConnection;
import org.gms.util.PacketCreator;

import java.sql.Connection;
import java.sql.SQLException;

public final class DeleteCharHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(DeleteCharHandler.class);

    @Override
    public void handlePacket(InPacket p, Client c) {
        String pic = p.readString();
        int cid = p.readInt();
        if (c.checkPic(pic)) {
            // 仅查询当前账号的角色，在同一快照中完成家族、公会和转区资格检查。
            int accountId = c.getAccID();
            try (Connection con = DatabaseConnection.getConnection()) {
                var row = BorrowedMapper.call(con, GameLoginMapper.class, mapper -> mapper.deletion(accountId, cid));
                if (row == null) {
                    c.sendPacket(PacketCreator.deleteCharResponse(cid, 0x09));
                    return;
                }
                if (row.guildId() != 0 && row.guildRank() <= 1) {
                    c.sendPacket(PacketCreator.deleteCharResponse(cid, 0x16));
                    return;
                }
                if (row.familyId() != -1) {
                    Family family = Server.getInstance().getWorld(row.world()).getFamily(row.familyId());
                    if (family != null && family.getTotalMembers() > 1) {
                        c.sendPacket(PacketCreator.deleteCharResponse(cid, 0x1D));
                        return;
                    }
                }
                if (row.pendingTransfer()) {
                    c.sendPacket(PacketCreator.deleteCharResponse(cid, 0x1A));
                    return;
                }
            } catch (SQLException e) {
                log.error("Failed to delete chrId {}", cid, e);
                c.sendPacket(PacketCreator.deleteCharResponse(cid, 0x09));
                return;
            }
            if (c.getAccID() == accountId && c.deleteCharacter(cid, accountId)) {
                log.info("Account {} deleted chrId {}", c.getAccountName(), cid);
                c.sendPacket(PacketCreator.deleteCharResponse(cid, 0));
            } else {
                c.sendPacket(PacketCreator.deleteCharResponse(cid, 0x09));
            }
        } else {
            c.sendPacket(PacketCreator.deleteCharResponse(cid, 0x14));
        }
    }
}
