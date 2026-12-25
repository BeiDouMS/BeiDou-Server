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

import java.util.List;
import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.BBSOperationDataService;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.net.server.guild.GuildPackets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.SQLException;

public final class BBSOperationHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(BBSOperationHandler.class);

    private String correctLength(String in, int maxSize) {
        return in.length() > maxSize ? in.substring(0, maxSize) : in;
    }

    @Override
    public void handlePacket(InPacket p, Client c) {
        if (c.getPlayer().getGuildId() < 1) {
            return;
        }
        byte mode = p.readByte();
        int localthreadid = 0;
        switch (mode) {
            case 0:
                boolean bEdit = p.readByte() == 1;
                if (bEdit) {
                    localthreadid = p.readInt();
                }
                boolean bNotice = p.readByte() == 1;
                String title = correctLength(p.readString(), 25);
                String text = correctLength(p.readString(), 600);
                int icon = p.readInt();
                if (icon >= 0x64 && icon <= 0x6a) {
                    if (!c.getPlayer().haveItemWithId(5290000 + icon - 0x64, false)) {
                        return;
                    }
                } else if (icon < 0 || icon > 3) {
                    return;
                }
                if (!bEdit) {
                    newBBSThread(c, title, text, icon, bNotice);
                } else {
                    editBBSThread(c, title, text, icon, localthreadid);
                }
                break;
            case 1:
                localthreadid = p.readInt();
                deleteBBSThread(c, localthreadid);
                break;
            case 2:
                int start = p.readInt();
                listBBSThreads(c, start * 10);
                break;
            case 3: // list thread + reply, following by id (int)
                localthreadid = p.readInt();
                displayThread(c, localthreadid);
                break;
            case 4: // reply
                localthreadid = p.readInt();
                text = correctLength(p.readString(), 25);
                newBBSReply(c, localthreadid, text);
                break;
            case 5: // delete reply
                p.readInt(); // we don't use this
                int replyid = p.readInt();
                deleteBBSReply(c, replyid);
                break;
            default:
                //System.out.println("Unhandled BBS mode: " + slea.toString());
        }
    }

    private static void listBBSThreads(Client c, int start) {
        try (var store = BBSOperationDataService.open()) {
            {
                var rs = store.listBBSThreadsSelectBbsThreads(c.getPlayer().getGuildId());
                c.sendPacket(GuildPackets.BBSThreadList(rs, start));
            }
        } catch (SQLException se) {
            se.printStackTrace();
        }
    }

    private static void newBBSReply(Client c, int localthreadid, String text) {
        if (c.getPlayer().getGuildId() <= 0) {
            return;
        }
        try (var store = BBSOperationDataService.open()) {
            final int threadid;
            {
                {
                    StoreRow threadRS = StoreRow.first(store.newBBSReplySelectBbsThreads(c.getPlayer().getGuildId(), localthreadid));
                    if (threadRS == null) {
                        return;
                    }

                    threadid = threadRS.getInt("threadid");
                }
            }

            store.newBBSReplyInsertBbsReplies(threadid, c.getPlayer().getId(), currentServerTime(), text);

            store.newBBSReplyUpdateBbsThreads(threadid);

            displayThread(c, localthreadid);
        } catch (SQLException se) {
            se.printStackTrace();
        }
    }

    private static void editBBSThread(Client client, String title, String text, int icon, int localthreadid) {
        Character chr = client.getPlayer();
        if (chr.getGuildId() < 1) {
            return;
        }
        try (var store = BBSOperationDataService.open()) {
            store.editBBSThreadUpdateBbsThreads(title, currentServerTime(), icon, text, chr.getGuildId(), localthreadid, chr.getId(), chr.getGuildRank() < 3);

            displayThread(client, localthreadid);
        } catch (SQLException se) {
            se.printStackTrace();
        }
    }

    private static void newBBSThread(Client client, String title, String text, int icon, boolean bNotice) {
        Character chr = client.getPlayer();
        if (chr.getGuildId() <= 0) {
            return;
        }
        int nextId = 0;
        try (var store = BBSOperationDataService.open()) {
            if (!bNotice) {
                {
                    {
                        StoreRow rs = StoreRow.required(store.newBBSThreadSelectBbsThreads(chr.getGuildId()));

                        nextId = rs.getInt("lastLocalId") + 1;
                    }
                }
            }

            store.newBBSThreadInsertBbsThreads(chr.getId(), title, currentServerTime(), icon, text, chr.getGuildId(), nextId);

            displayThread(client, nextId);
        } catch (SQLException se) {
            se.printStackTrace();
        }

    }

    public static void deleteBBSThread(Client client, int localthreadid) {
        Character mc = client.getPlayer();
        if (mc.getGuildId() <= 0) {
            return;
        }

        try (var store = BBSOperationDataService.open()) {
            final int threadid;
            {
                {
                    StoreRow threadRS = StoreRow.first(store.deleteBBSThreadSelectBbsThreads(mc.getGuildId(), localthreadid));
                    if (threadRS == null) {
                        return;
                    }

                    if (mc.getId() != threadRS.getInt("postercid") && mc.getGuildRank() > 2) {
                        return;
                    }

                    threadid = threadRS.getInt("threadid");
                }
            }

            store.deleteBBSThreadDeleteBbsReplies(threadid);

            store.deleteBBSThreadDeleteBbsThreads(threadid);
        } catch (SQLException se) {
            se.printStackTrace();
        }
    }

    public static void deleteBBSReply(Client client, int replyid) {
        Character mc = client.getPlayer();
        if (mc.getGuildId() <= 0) {
            return;
        }

        final int threadid;
        try (var store = BBSOperationDataService.open()) {
            {
                {
                    StoreRow rs = StoreRow.first(store.deleteBBSReplySelectBbsReplies(replyid));
                    if (rs == null) {
                        return;
                    }

                    if (mc.getId() != rs.getInt("postercid") && mc.getGuildRank() > 2) {
                        return;
                    }

                    threadid = rs.getInt("threadid");
                }
            }

            store.deleteBBSReplyDeleteBbsReplies(replyid);

            store.deleteBBSReplyUpdateBbsThreads(threadid);

            displayThread(client, threadid, false);
        } catch (SQLException se) {
            se.printStackTrace();
        }
    }

    public static void displayThread(Client client, int threadid) {
        displayThread(client, threadid, true);
    }

    public static void displayThread(Client client, int threadid, boolean bIsThreadIdLocal) {
        Character mc = client.getPlayer();
        if (mc.getGuildId() <= 0) {
            return;
        }

        try (var store = BBSOperationDataService.open()) {
            // TODO clean up this block and use try-with-resources
            {
                StoreRow threadRS = StoreRow.first(bIsThreadIdLocal ? store.displayThreadSelectBbsThreads(mc.getGuildId(), threadid) : store.displayThreadSelectBbsThreads2(mc.getGuildId(), threadid));
                if (threadRS == null) {
                    return;
                }
                List<StoreRow> repliesRS = List.of();
                {
                    if (threadRS.getInt("replycount") >= 0) {
                        repliesRS = store.displayThreadSelectBbsReplies(!bIsThreadIdLocal ? threadid : threadRS.getInt("threadid"));
                    }
                    client.sendPacket(GuildPackets.showThread(bIsThreadIdLocal ? threadid : threadRS.getInt("localthreadid"), threadRS, repliesRS));
                }
            }
        } catch (SQLException se) {
            log.error("Error displaying thread", se);
        } catch (RuntimeException re) {//btw we get this everytime for some reason, but replies work!
            log.error("The number of reply rows does not match the replycount in thread.", re);
        }
    }
}
