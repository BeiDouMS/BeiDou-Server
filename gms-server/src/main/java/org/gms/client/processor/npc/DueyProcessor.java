/*
	This file is part of the OdinMS Maple Story Server
    Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
		       Matthias Butz <matze@odinms.de>
		       Jan Christian Meyer <vimes@odinms.de>

    Copyleft (L) 2016 - 2019 RonanLana (HeavenMS)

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
package org.gms.client.processor.npc;

import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.DueyDataService;
import org.gms.service.DueySettlement;
import org.gms.util.I18nUtil;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.autoban.AutobanFactory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ItemFactory;
import org.gms.config.GameConfig;
import org.gms.constants.id.ItemId;
import org.gms.net.server.channel.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.server.DueyPackage;
import org.gms.server.Trade;
import org.gms.util.PacketCreator;
import org.gms.util.Pair;

import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.LinkedList;
import java.util.List;

/**
 * @author RonanLana - synchronization of Duey modules
 */
public class DueyProcessor {
    private static final Logger log = LoggerFactory.getLogger(DueyProcessor.class);

    public enum Actions {
        TOSERVER_RECV_ITEM(0x00),
        TOSERVER_SEND_ITEM(0x02),
        TOSERVER_CLAIM_PACKAGE(0x04),
        TOSERVER_REMOVE_PACKAGE(0x05),
        TOSERVER_CLOSE_DUEY(0x07),
        TOCLIENT_OPEN_DUEY(0x08),
        TOCLIENT_SEND_ENABLE_ACTIONS(0x09),
        TOCLIENT_SEND_NOT_ENOUGH_MESOS(0x0A),
        TOCLIENT_SEND_INCORRECT_REQUEST(0x0B),
        TOCLIENT_SEND_NAME_DOES_NOT_EXIST(0x0C),
        TOCLIENT_SEND_SAMEACC_ERROR(0x0D),
        TOCLIENT_SEND_RECEIVER_STORAGE_FULL(0x0E),
        TOCLIENT_SEND_RECEIVER_UNABLE_TO_RECV(0x0F),
        TOCLIENT_SEND_RECEIVER_STORAGE_WITH_UNIQUE(0x10),
        TOCLIENT_SEND_MESO_LIMIT(0x11),
        TOCLIENT_SEND_SUCCESSFULLY_SENT(0x12),
        TOCLIENT_RECV_UNKNOWN_ERROR(0x13),
        TOCLIENT_RECV_ENABLE_ACTIONS(0x14),
        TOCLIENT_RECV_NO_FREE_SLOTS(0x15),
        TOCLIENT_RECV_RECEIVER_WITH_UNIQUE(0x16),
        TOCLIENT_RECV_SUCCESSFUL_MSG(0x17),
        TOCLIENT_RECV_PACKAGE_MSG(0x1B);
        final byte code;

        Actions(int code) {
            this.code = (byte) code;
        }

        public byte getCode() {
            return code;
        }
    }

    private static Pair<Integer, Integer> getAccountCharacterIdFromCNAME(String name) {
        Pair<Integer, Integer> ids = new Pair<>(-1, -1);
        try (var store = DueyDataService.open()) {
            StoreRow rs = StoreRow.first(store.getAccountCharacterIdFromCNAMESelectCharacters(name));
            if (rs != null) {
                ids.left = rs.getInt("accountid");
                ids.right = rs.getInt("id");
            }
        } catch (SQLException e) {
            failed(0, e);
        }

        return ids;
    }

    private static void showDueyNotification(Client c, Character player) {
        try (var store = DueyDataService.open()) {
            StoreRow rs = StoreRow.first(store.showDueyNotificationSelectDueypackages(player.getId()));
            if (rs != null) {
                store.showDueyNotificationUpdateDueypackages(player.getId());
                c.sendPacket(PacketCreator.sendDueyParcelReceived(rs.getString("SenderName"), rs.getInt("Type") == 1));
            }
        } catch (SQLException e) {
            failed(0, e);
        }
    }

    private static DueyPackage getPackageFromDB(DueyDataService store, StoreRow rs) {
        try {
            int packageId = rs.getInt("PackageId");

            List<Pair<Item, InventoryType>> dueyItems = ItemFactory.DUEY.loadItems(store.connection(), packageId, false);
            if (dueyItems.size() > 1) throw new SQLException();
            DueyPackage dueypack;

            if (!dueyItems.isEmpty()) {     // in a duey package there's only one item
                dueypack = new DueyPackage(packageId, dueyItems.get(0).getLeft());
            } else {
                dueypack = new DueyPackage(packageId);
            }

            dueypack.setSender(rs.getString("SenderName"));
            dueypack.setMesos(rs.getLong("Mesos"));
            dueypack.setSentTime(rs.getTimestamp("TimeStamp"), rs.getBoolean("Type"));
            dueypack.setMessage(rs.getString("Message"));
            dueypack.setReceiverId(rs.getInt("ReceiverId"));

            return dueypack;
        } catch (SQLException sqle) {
            failed(0, sqle);
            return null;
        }
    }

    private static List<DueyPackage> loadPackages(Character chr) {
        List<DueyPackage> packages = new LinkedList<>();
        try (var store = DueyDataService.open()) {
            for (StoreRow rs : store.loadPackagesSelectDueypackages(chr.getId())) {
                DueyPackage dueypack = getPackageFromDB(store, rs);
                if (dueypack != null) packages.add(dueypack);
            }

        } catch (SQLException e) {
            failed(0, e);
        }

        return packages;
    }

    private static void failed(int packageId, Exception error) {
        log.error(I18nUtil.getLogMessage("Duey.failed", packageId), error);
    }

    private static boolean disconnected(Client client) {
        Character chr = client.getPlayer();
        if (chr != null && chr.requiresMerchantReload()) {
            if (client.isSessionActive()) client.closeSession();
            return true;
        }
        return chr == null;
    }

    public static void dueySendItem(Client c, byte invTypeId, short itemPos, short amount, long sendMesos, String sendMessage, String recipient, boolean quick) {
        if (c.tryacquireClient()) {
            try {
                if (c.getPlayer().isGM() && c.getPlayer().gmLevel() < GameConfig.getServerInt("minimum_gm_level_to_use_duey")) {
                    c.getPlayer().message("You cannot use Duey to send items at your GM level.");
                    log.info(String.format("GM %s tried to send a package to %s", c.getPlayer().getName(), recipient));
                    c.sendPacket(PacketCreator.sendDueyMSG(DueyProcessor.Actions.TOCLIENT_SEND_INCORRECT_REQUEST.getCode()));
                    return;
                }

                // 修复发快递给别人扣钱的问题
                if (sendMesos < 0) {
                    AutobanFactory.PACKET_EDIT.alert(c.getPlayer(), c.getPlayer().getName() + " tried to packet edit with sendMesos on duey.");
                    log.warn("Chr {} tried to use duey with mesos {}", c.getPlayer().getName(), sendMesos);
                    c.disconnect(true, false);
                    return;
                }
                long fee = Trade.getFee(sendMesos);
                if (sendMessage != null && sendMessage.length() > 100) {
                    AutobanFactory.PACKET_EDIT.alert(c.getPlayer(), c.getPlayer().getName() + " tried to packet edit with Quick Delivery on duey.");
                    log.warn("Chr {} tried to use duey with too long of a text", c.getPlayer().getName());
                    c.disconnect(true, false);
                    return;
                }
                if (!quick) {
                    fee += 5000;
                } else if (!c.getPlayer().haveItem(ItemId.QUICK_DELIVERY_TICKET)) {
                    AutobanFactory.PACKET_EDIT.alert(c.getPlayer(), c.getPlayer().getName() + " tried to packet edit with Quick Delivery on duey.");
                    log.warn("Chr {} tried to use duey with Quick Delivery without a ticket, mesos {} and amount {}", c.getPlayer().getName(), sendMesos, amount);
                    c.disconnect(true, false);
                    return;
                }

                long finalcost = sendMesos > Integer.MAX_VALUE - fee ? -1 : sendMesos + fee;
                if (finalcost < 0 || finalcost > Integer.MAX_VALUE || (amount < 1 && sendMesos == 0)) {
                    AutobanFactory.PACKET_EDIT.alert(c.getPlayer(), c.getPlayer().getName() + " tried to packet edit with duey.");
                    log.warn("Chr {} tried to use duey with mesos {} and amount {}", c.getPlayer().getName(), sendMesos, amount);
                    c.disconnect(true, false);
                    return;
                }

                if (c.getPlayer().getMeso() < finalcost) {
                    c.sendPacket(PacketCreator.sendDueyMSG(DueyProcessor.Actions.TOCLIENT_SEND_NOT_ENOUGH_MESOS.getCode()));
                    return;
                }

                var accIdCid = getAccountCharacterIdFromCNAME(recipient);
                var recipientAccId = accIdCid.getLeft();
                var recipientCid = accIdCid.getRight();

                if (recipientAccId == -1 || recipientCid == -1) {
                    c.sendPacket(PacketCreator.sendDueyMSG(DueyProcessor.Actions.TOCLIENT_SEND_NAME_DOES_NOT_EXIST.getCode()));
                    return;
                }

                if (recipientAccId == c.getAccID()) {
                    c.sendPacket(PacketCreator.sendDueyMSG(DueyProcessor.Actions.TOCLIENT_SEND_SAMEACC_ERROR.getCode()));
                    return;
                }

                try {
                    if (!DueySettlement.send(c.getPlayer(), invTypeId, itemPos, amount, sendMesos,
                            finalcost, sendMessage, recipientCid, quick)) {
                        if (!disconnected(c)) c.sendPacket(PacketCreator.sendDueyMSG(Actions.TOCLIENT_SEND_INCORRECT_REQUEST.getCode()));
                        return;
                    }
                } catch (RuntimeException error) {
                    failed(0, error);
                    if (!disconnected(c)) c.sendPacket(PacketCreator.sendDueyMSG(Actions.TOCLIENT_SEND_INCORRECT_REQUEST.getCode()));
                    return;
                }
                c.sendPacket(PacketCreator.sendDueyMSG(Actions.TOCLIENT_SEND_SUCCESSFULLY_SENT.getCode()));

                Client rClient = null;
                int channel = c.getWorldServer().find(recipient);
                if (channel > -1) {
                    Channel rcserv = c.getWorldServer().getChannel(channel);
                    if (rcserv != null) {
                        Character rChr = rcserv.getPlayerStorage().getCharacterByName(recipient);
                        if (rChr != null) {
                            rClient = rChr.getClient();
                        }
                    }
                }

                if (rClient != null && rClient.isLoggedIn() && !rClient.getPlayer().isAwayFromWorld()) {
                    showDueyNotification(rClient, rClient.getPlayer());
                }
            } finally {
                c.releaseClient();
            }
        }
    }

    public static void dueyRemovePackage(Client c, int packageId, boolean playerRemove) {
        if (playerRemove) receive(c, packageId, true);
    }

    public static void dueyClaimPackage(Client c, int packageId) {
        receive(c, packageId, false);
    }

    private static void receive(Client c, int packageId, boolean discard) {
        if (!c.tryacquireClient()) {
            c.sendPacket(PacketCreator.sendDueyMSG(Actions.TOCLIENT_RECV_UNKNOWN_ERROR.getCode()));
            return;
        }
        try {
            Character chr = c.getPlayer();
            if (chr == null || disconnected(c)) return;
            DueySettlement.Result result;
            try {
                if (discard) {
                    result = chr.isLoggedIn() && DueySettlement.discard(packageId, chr.getId(), null)
                            ? DueySettlement.Result.OK : DueySettlement.Result.UNKNOWN;
                } else {
                    result = DueySettlement.claim(c, packageId);
                }
            } catch (SQLException | RuntimeException error) {
                failed(packageId, error);
                result = DueySettlement.Result.UNKNOWN;
            }
            if (disconnected(c)) return;
            if (result == DueySettlement.Result.OK) {
                c.sendPacket(PacketCreator.removeItemFromDuey(discard, packageId));
                return;
            }
            Actions error = switch (result) {
                case FULL -> Actions.TOCLIENT_RECV_NO_FREE_SLOTS;
                case UNIQUE -> Actions.TOCLIENT_RECV_RECEIVER_WITH_UNIQUE;
                default -> Actions.TOCLIENT_RECV_UNKNOWN_ERROR;
            };
            c.sendPacket(PacketCreator.sendDueyMSG(error.getCode()));
        } finally {
            c.releaseClient();
        }
    }

    public static void dueySendTalk(Client c, boolean quickDelivery) {
        if (c.tryacquireClient()) {
            try {
                long timeNow = System.currentTimeMillis();
                if (timeNow - c.getPlayer().getNpcCooldown() < GameConfig.getServerInt("block_npc_race_condition")) {
                    c.sendPacket(PacketCreator.enableActions());
                    return;
                }
                c.getPlayer().setNpcCooldown(timeNow);

                if (quickDelivery) {
                    c.sendPacket(PacketCreator.sendDuey(0x1A, null));
                } else {
                    c.sendPacket(PacketCreator.sendDuey(0x8, loadPackages(c.getPlayer())));
                }
            } finally {
                c.releaseClient();
            }
        }
    }

    public static void dueyCreatePackage(Item item, long mesos, String sender, int recipientCid) {
        try {
            DueySettlement.issue(item, mesos, sender, recipientCid);
        } catch (SQLException | RuntimeException failure) {
            failed(0, failure);
        }
    }

    public static void runDueyExpireSchedule() {
        Timestamp cutoff = DueySettlement.cutoff();
        int after = 0;
        try {
            while (true) {
                List<StoreRow> page;
                try (var store = DueyDataService.open()) {
                    page = store.expired(cutoff, after);
                }
                if (page.isEmpty()) return;
                for (StoreRow row : page) {
                    after = Math.toIntExact(row.getLong("PackageId"));
                    try {
                        DueySettlement.discard(after, row.getInt("ReceiverId"), cutoff);
                    } catch (SQLException | RuntimeException failure) {
                        failed(after, failure);
                    }
                }
            }
        } catch (SQLException | RuntimeException failure) {
            failed(after, failure);
        }
    }
}
