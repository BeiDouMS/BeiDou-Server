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

import org.gms.dao.JdbcStatements;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ItemMarket;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.manipulator.DropCapacity;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.Packet;
import org.gms.net.server.Server;
import org.gms.net.server.channel.Channel;
import org.gms.server.CashShop;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.server.ItemInformationProvider;
import org.gms.server.MTSItemInfo;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.MtsSearchMapper;
import org.gms.util.DatabaseConnection;
import org.gms.util.PacketCreator;
import org.gms.util.Pair;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

public final class MTSHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(MTSHandler.class);

    private static boolean receiveEquipment(Client c, Connection con, int listing, Equip item, PreparedStatement delete) {
        Character chr = c.getPlayer();
        synchronized (chr) {
            return InventoryTransfer.withLocks(List.of(chr.getInventory(InventoryType.EQUIP)), () -> {
                var plan = DropCapacity.plan(c, List.of(item));
                var transfer = plan == null ? null : InventoryTransfer.receive(plan);
                var incoming = new ArrayList<Pair<Item, InventoryType>>();
                if (transfer == null || !transfer.project(incoming) || incoming.size() != 1) return false;
                Item target = incoming.getFirst().getLeft();
                try {
                    con.setAutoCommit(false);
                    try {
                        if (delete.executeUpdate() != 1) throw new SQLException("Stale market listing");
                        ItemMarket.MTS.deliver(con, listing, chr.getId(), target);
                    } catch (SQLException | RuntimeException | Error failure) {
                        con.rollback();
                        throw failure;
                    }
                    // 提交响应丢失时不能继续使用旧内存，也不能持锁等待第二条连接。
                    try {
                        con.commit();
                        if (!transfer.apply(() -> true)) throw new IllegalStateException("Market slot changed under lock");
                    } catch (SQLException | RuntimeException | Error uncertain) {
                        chr.requireInventoryReload();
                        if (c.isSessionActive()) c.closeSession();
                        throw uncertain;
                    }
                } catch (SQLException failure) {
                    log.warn("MTS equipment receipt failed", failure);
                    return false;
                }
                item.setPosition(target.getPosition());
                transfer.notifyPlayer(chr);
                return true;
            });
        }
    }

    @Override
    public void handlePacket(InPacket p, Client c) {
        // TODO add karma-to-untradeable flag on sold items here

        if (!c.getPlayer().getCashShop().isOpened()) {
            return;
        }
        if (p.available() > 0) {
            byte op = p.readByte();
            switch (op) {
            case 2: { //put item up for sale
                byte itemtype = p.readByte();
                int itemid = p.readInt();
                p.readShort();
                p.skip(7);
                short stars = 1;
                if (itemtype == 1) {
                    p.skip(32);
                } else {
                    stars = p.readShort();
                }
                p.readString(); // another useless thing (owner)
                if (itemtype == 1) {
                    p.skip(32);
                } else {
                    p.readShort();
                }
                short slot;
                short quantity;
                if (itemtype != 1) {
                    if (itemid / 10000 == 207 || itemid / 10000 == 233) {
                        p.skip(8);
                    }
                    slot = (short) p.readInt();
                } else {
                    slot = (short) p.readInt();
                }
                if (itemtype != 1) {
                    if (itemid / 10000 == 207 || itemid / 10000 == 233) {
                        quantity = stars;
                        p.skip(4);
                    } else {
                        quantity = (short) p.readInt();
                    }
                } else {
                    quantity = (byte) p.readInt();
                }
                int price = p.readInt();
                if (itemtype == 1) {
                    quantity = 1;
                }
                if (quantity < 0 || price < 110) {
                    return;
                }
                InventoryType invType = ItemConstants.getInventoryType(itemid);
                // 先查挂单数，不过10才继续（避免扣完物品后再回滚）
                int currentListings;
                try (Connection con = DatabaseConnection.getConnection();
                        PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "handlePacketSelectMtsItems"))) {
                    ps.setInt(1, c.getPlayer().getId());
                    ResultSet rs = ps.executeQuery();
                    currentListings = (rs.next()) ? rs.getInt(1) : 0;
                } catch (SQLException e) {
                    e.printStackTrace();
                    return;
                }
                if (currentListings > 10) {
                    c.getPlayer().dropMessage(1, "You already have 10 items up for auction!");
                    c.sendPacket(getMTS(1, 0, 0));
                    c.sendPacket(PacketCreator.transferInventory(getTransfer(c.getPlayer().getId())));
                    c.sendPacket(PacketCreator.notYetSoldInv(getNotYetSold(c.getPlayer().getId())));
                    return;
                }

                Inventory inv = c.getPlayer().getInventory(invType);
                inv.lockInventory();
                Item i;
                try {
                    Item checkItem = inv.getItem(slot);
                    if (checkItem == null || checkItem.getItemId() != itemid || c.getPlayer().getItemQuantity(itemid, false) < quantity) {
                        return;
                    }
                    if (c.getPlayer().getMeso() < 5000) {
                        return;
                    }
                    if (checkItem instanceof Equip && (quantity != 1 || checkItem.getQuantity() != 1)) return;
                    i = checkItem.copyForTransfer();
                    InventoryManipulator.removeFromSlot(c, invType, slot, quantity, false);
                } finally {
                    inv.unlockInventory();
                }
                if (i != null) {
                    boolean committingEquipment = false;
                    try (Connection con = DatabaseConnection.getConnection()) {

                        LocalDate now = LocalDate.now();
                        LocalDate sellEnd = now.plusDays(7);
                        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");
                        String date = sellEnd.format(formatter);

                        if (!i.getInventoryType().equals(InventoryType.EQUIP)) {
                            Item item = i;
                            try (PreparedStatement pse = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "handlePacketInsertMtsItems"))) {
                                pse.setInt(1, 1);
                                pse.setInt(2, invType.getType());
                                pse.setInt(3, item.getItemId());
                                pse.setInt(4, quantity);
                                pse.setLong(5, item.getExpiration());
                                pse.setString(6, item.getGiftFrom());
                                pse.setInt(7, c.getPlayer().getId());
                                pse.setInt(8, price);
                                pse.setString(9, item.getOwner());
                                pse.setString(10, c.getPlayer().getName());
                                pse.setString(11, date);
                                pse.executeUpdate();
                            }
                        } else {
                            Equip equip = (Equip) i;
                            con.setAutoCommit(false);
                            try (PreparedStatement pse = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "handlePacketInsertMtsItems2"), Statement.RETURN_GENERATED_KEYS)) {
                                pse.setInt(1, 1);
                                pse.setInt(2, invType.getType());
                                pse.setInt(3, equip.getItemId());
                                pse.setInt(4, quantity);
                                pse.setLong(5, equip.getExpiration());
                                pse.setString(6, equip.getGiftFrom());
                                pse.setInt(7, c.getPlayer().getId());
                                pse.setInt(8, price);
                                pse.setInt(9, equip.getUpgradeSlots());
                                pse.setInt(10, equip.getLevel());
                                pse.setInt(11, equip.getStr());
                                pse.setInt(12, equip.getDex());
                                pse.setInt(13, equip.getInt());
                                pse.setInt(14, equip.getLuk());
                                pse.setInt(15, equip.getHp());
                                pse.setInt(16, equip.getMp());
                                pse.setInt(17, equip.getWatk());
                                pse.setInt(18, equip.getMatk());
                                pse.setInt(19, equip.getWdef());
                                pse.setInt(20, equip.getMdef());
                                pse.setInt(21, equip.getAcc());
                                pse.setInt(22, equip.getAvoid());
                                pse.setInt(23, equip.getHands());
                                pse.setInt(24, equip.getSpeed());
                                pse.setInt(25, equip.getJump());
                                pse.setInt(26, 0);
                                pse.setString(27, equip.getOwner());
                                pse.setString(28, c.getPlayer().getName());
                                pse.setString(29, date);
                                pse.setInt(30, equip.getVicious());
                                pse.setInt(31, equip.getFlag());
                                pse.setInt(32, equip.getItemExp());
                                pse.setByte(33, equip.getItemLevel()); // thanks Jefe for noticing missing itemlevel labels
                                pse.setInt(34, equip.getRingId());
                                if (pse.executeUpdate() != 1) throw new SQLException("MTS listing failed");
                                try (ResultSet keys = pse.getGeneratedKeys()) {
                                    if (!keys.next()) throw new SQLException("MTS listing missing");
                                    ItemMarket.MTS.hold(con, keys.getLong(1), c.getPlayer().getId(), equip);
                                }
                                committingEquipment = true;
                                con.commit();
                            } catch (SQLException | RuntimeException | Error failure) {
                                con.rollback();
                                throw failure;
                            }
                        }

                    } catch (SQLException e) {
                        if (committingEquipment) {
                            // 提交回执丢失时先用新连接核对持有链，不能盲目补发一份。
                            try (Connection check = DatabaseConnection.getConnection()) {
                                if (ItemMarket.MTS.stillHeldBySource(check, i)) {
                                    InventoryManipulator.addFromDrop(c, i, false);
                                    return;
                                }
                            } catch (SQLException unknown) {
                                log.error("MTS equipment settlement requires verification", unknown);
                                return;
                            }
                        } else {
                            InventoryManipulator.addFromDrop(c, i, false);
                            return;
                        }
                    }
                    c.getPlayer().gainMeso(-5000, false);
                    c.sendPacket(PacketCreator.MTSConfirmSell());
                    c.sendPacket(getMTS(1, 0, 0));
                    c.enableCSActions();
                    c.sendPacket(PacketCreator.transferInventory(getTransfer(c.getPlayer().getId())));
                    c.sendPacket(PacketCreator.notYetSoldInv(getNotYetSold(c.getPlayer().getId())));
                }
                break;
            }
            case 3: //send offer for wanted item
                break;
            case 4: //list wanted item
                p.readInt();
                p.readInt();
                p.readInt();
                p.readShort();
                p.readString();
                break;
            case 5: { //change page
                int tab = p.readInt();
                int type = p.readInt();
                int page = p.readInt();
                c.getPlayer().changePage(page);
                if (tab == 4 && type == 0) {
                    c.sendPacket(getCart(c.getPlayer().getId()));
                } else if (tab == c.getPlayer().getCurrentTab() && type == c.getPlayer().getCurrentType() && c.getPlayer().getSearch() != null) {
                    c.sendPacket(getMTSSearch(tab, type, c.getPlayer().getCi(), c.getPlayer().getSearch(), page));
                } else {
                    c.getPlayer().setSearch(null);
                    c.sendPacket(getMTS(tab, type, page));
                }
                c.getPlayer().changeTab(tab);
                c.getPlayer().changeType(type);
                c.enableCSActions();
                c.sendPacket(PacketCreator.transferInventory(getTransfer(c.getPlayer().getId())));
                c.sendPacket(PacketCreator.notYetSoldInv(getNotYetSold(c.getPlayer().getId())));
                break;
            }
            case 6: { //search
                int tab = p.readInt();
                int type = p.readInt();
                p.readInt();
                int ci = p.readInt();
                String search = p.readString();
                c.getPlayer().setSearch(search);
                c.getPlayer().changeTab(tab);
                c.getPlayer().changeType(type);
                c.getPlayer().changeCI(ci);
                c.enableCSActions();
                c.sendPacket(PacketCreator.enableActions());
                c.sendPacket(getMTSSearch(tab, type, ci, search, c.getPlayer().getCurrentPage()));
                c.sendPacket(PacketCreator.showMTSCash(c.getPlayer()));
                c.sendPacket(PacketCreator.transferInventory(getTransfer(c.getPlayer().getId())));
                c.sendPacket(PacketCreator.notYetSoldInv(getNotYetSold(c.getPlayer().getId())));
                break;
            }
            case 7: { //cancel sale
                int id = p.readInt(); // id of the item
                try (Connection con = DatabaseConnection.getConnection()) {
                    try (PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "handlePacketUpdateMtsItems"))) {
                        ps.setInt(1, id);
                        ps.setInt(2, c.getPlayer().getId());
                        ps.executeUpdate();
                    }

                    try (PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "handlePacketDeleteMtsCart"))) {
                        ps.setInt(1, id);
                        ps.executeUpdate();
                    }
                } catch (SQLException e) {
                    e.printStackTrace();
                }
                c.enableCSActions();
                c.sendPacket(getMTS(c.getPlayer().getCurrentTab(), c.getPlayer().getCurrentType(),
                        c.getPlayer().getCurrentPage()));
                c.sendPacket(PacketCreator.notYetSoldInv(getNotYetSold(c.getPlayer().getId())));
                c.sendPacket(PacketCreator.transferInventory(getTransfer(c.getPlayer().getId())));
                break;
            }
            case 8: { // transfer item from transfer inv.
                int id = p.readInt(); // id of the item
                try (Connection con = DatabaseConnection.getConnection()) {
                    try (PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "handlePacketSelectMtsItems2"))) {
                        ps.setInt(1, c.getPlayer().getId());
                        ps.setInt(2, id);
                        ResultSet rs = ps.executeQuery();
                        if (rs.next()) {
                            Item i;
                            if (rs.getInt("type") != 1) {
                                Item ii = new Item(rs.getInt("itemid"), (short) 0, (short) rs.getInt("quantity"));
                                ii.setOwner(rs.getString("owner"));
                                ii.setPosition(
                                        c.getPlayer().getInventory(ItemConstants.getInventoryType(rs.getInt("itemid")))
                                                .getNextFreeSlot());
                                i = ii.copy();
                            } else {
                                Equip equip = new Equip(rs.getInt("itemid"), (byte) rs.getInt("position"), -1);
                                equip.setOwner(rs.getString("owner"));
                                equip.setQuantity((short) 1);
                                equip.setAcc((short) rs.getInt("acc"));
                                equip.setAvoid((short) rs.getInt("avoid"));
                                equip.setDex((short) rs.getInt("dex"));
                                equip.setHands((short) rs.getInt("hands"));
                                equip.setHp((short) rs.getInt("hp"));
                                equip.setInt((short) rs.getInt("int"));
                                equip.setJump((short) rs.getInt("jump"));
                                equip.setLuk((short) rs.getInt("luk"));
                                equip.setMatk((short) rs.getInt("matk"));
                                equip.setMdef((short) rs.getInt("mdef"));
                                equip.setMp((short) rs.getInt("mp"));
                                equip.setSpeed((short) rs.getInt("speed"));
                                equip.setStr((short) rs.getInt("str"));
                                equip.setWatk((short) rs.getInt("watk"));
                                equip.setWdef((short) rs.getInt("wdef"));
                                equip.setUpgradeSlots((byte) rs.getInt("upgradeslots"));
                                equip.setLevel((byte) rs.getInt("level"));
                                equip.setItemLevel(rs.getByte("itemlevel"));
                                equip.setItemExp(rs.getInt("itemexp"));
                                equip.setRingId(rs.getInt("ringid"));
                                equip.setVicious((byte) rs.getInt("vicious"));
                                equip.setFlag((short) rs.getInt("flag"));
                                equip.setExpiration(rs.getLong("expiration"));
                                equip.setGiftFrom(rs.getString("giftFrom"));
                                equip.setPosition(
                                        c.getPlayer().getInventory(ItemConstants.getInventoryType(rs.getInt("itemid")))
                                                .getNextFreeSlot());
                                if (equip.getPosition() <= 0) return;
                                ItemMarket.MTS.restore(equip, ItemMarket.MTS.find(con, id, equip.getItemId()));
                                i = equip;
                            }
                            try (PreparedStatement pse = con.prepareStatement(
                                    JdbcStatements.sql(MTSHandler.class, "handlePacketDeleteMtsItems"))) {
                                pse.setInt(1, id);
                                pse.setInt(2, c.getPlayer().getId());
                                if (i instanceof Equip equip) {
                                    if (!receiveEquipment(c, con, id, equip, pse)) {
                                        c.enableCSActions();
                                        return;
                                    }
                                } else if (pse.executeUpdate() != 1 || !InventoryManipulator.addFromDrop(c, i, false)) {
                                    return;
                                }
                            }
                            c.enableCSActions();
                            c.sendPacket(getCart(c.getPlayer().getId()));
                            c.sendPacket(getMTS(c.getPlayer().getCurrentTab(), c.getPlayer().getCurrentType(),
                                    c.getPlayer().getCurrentPage()));
                            c.sendPacket(PacketCreator.MTSConfirmTransfer(i.getQuantity(), i.getPosition()));
                            c.sendPacket(PacketCreator.transferInventory(getTransfer(c.getPlayer().getId())));
                        }
                    }
                } catch (SQLException e) {
                    log.error("MTS Transfer error", e);
                }
                break;
            }
            case 9: { //add to cart
                int id = p.readInt(); // id of the item
                try (Connection con = DatabaseConnection.getConnection()) {
                    try (PreparedStatement ps1 = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "handlePacketSelectMtsItems3"))) {
                        ps1.setInt(1, id); // Dummy query, prevents adding to cart self owned items
                        ps1.setInt(2, c.getPlayer().getId());
                        try (ResultSet rs1 = ps1.executeQuery()) {
                            if (rs1.next()) {
                                PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "handlePacketSelectMtsCart"));
                                ps.setInt(1, c.getPlayer().getId());
                                ps.setInt(2, id);
                                try (ResultSet rs = ps.executeQuery()) {
                                    if (!rs.next()) {
                                        try (PreparedStatement pse = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "handlePacketInsertMtsCart"))) {
                                            pse.setInt(1, c.getPlayer().getId());
                                            pse.setInt(2, id);
                                            pse.executeUpdate();
                                        }
                                    }
                                }
                            }
                        }
                    }
                } catch (SQLException e) {
                    e.printStackTrace();
                }
                c.sendPacket(getMTS(c.getPlayer().getCurrentTab(), c.getPlayer().getCurrentType(), c.getPlayer().getCurrentPage()));
                c.enableCSActions();
                c.sendPacket(PacketCreator.enableActions());
                c.sendPacket(PacketCreator.transferInventory(getTransfer(c.getPlayer().getId())));
                c.sendPacket(PacketCreator.notYetSoldInv(getNotYetSold(c.getPlayer().getId())));
                break;
            }
            case 10: { //delete from cart
                int id = p.readInt(); // id of the item
                try (Connection con = DatabaseConnection.getConnection()) {
                    try (PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "handlePacketDeleteMtsCart2"))) {
                        ps.setInt(1, id);
                        ps.setInt(2, c.getPlayer().getId());
                        ps.executeUpdate();
                    }
                } catch (SQLException e) {
                    e.printStackTrace();
                }
                c.sendPacket(getCart(c.getPlayer().getId()));
                c.enableCSActions();
                c.sendPacket(PacketCreator.transferInventory(getTransfer(c.getPlayer().getId())));
                c.sendPacket(PacketCreator.notYetSoldInv(getNotYetSold(c.getPlayer().getId())));
                break;
            }
            case 12: //put item up for auction
                break;
            case 13: //cancel wanted cart thing
                break;
            case 14: //buy auction item now
                break;
            case 16: { //buy
                int id = p.readInt(); // id of the item
                try (Connection con = DatabaseConnection.getConnection();
                        PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "handlePacketSelectMtsItems4"))) {
                    ps.setInt(1, id);
                    ResultSet rs = ps.executeQuery();
                    if (rs.next()) {
                        int price = rs.getInt("price") + 100 + (int) (rs.getInt("price") * 0.1); // taxes
                        if (c.getPlayer().getCashShop().getCash(CashShop.NX_PREPAID) >= price) { // FIX
                            boolean alwaysnull = true;
                            for (Channel cserv : Server.getInstance().getAllChannels()) {
                                Character victim = cserv.getPlayerStorage().getCharacterById(rs.getInt("seller"));
                                if (victim != null) {
                                    victim.getCashShop().gainCash(4, rs.getInt("price"));
                                    alwaysnull = false;
                                }
                            }
                            if (alwaysnull) {
                                try (PreparedStatement pse = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "handlePacketSelectCharacters"))) {
                                    pse.setInt(1, rs.getInt("seller"));
                                    ResultSet rse = pse.executeQuery();
                                    if (rse.next()) {
                                        try (PreparedStatement psee = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "handlePacketUpdateAccounts"))) {
                                            psee.setInt(1, rs.getInt("price"));
                                            psee.setInt(2, rse.getInt("accountid"));
                                            psee.executeUpdate();
                                        }
                                    }
                                }
                            }
                            try (PreparedStatement pse = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "handlePacketUpdateMtsItems2"))) {
                                pse.setInt(1, c.getPlayer().getId());
                                pse.setInt(2, id);
                                pse.executeUpdate();
                            }
                            try (PreparedStatement pse = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "handlePacketDeleteMtsCart"))) {
                                pse.setInt(1, id);
                                pse.executeUpdate();
                            }
                            c.getPlayer().getCashShop().gainCash(4, -price);
                            c.enableCSActions();
                            c.sendPacket(getMTS(c.getPlayer().getCurrentTab(), c.getPlayer().getCurrentType(),c.getPlayer().getCurrentPage()));
                            c.sendPacket(PacketCreator.MTSConfirmBuy());
                            c.sendPacket(PacketCreator.showMTSCash(c.getPlayer()));
                            c.sendPacket(PacketCreator.transferInventory(getTransfer(c.getPlayer().getId())));
                            c.sendPacket(PacketCreator.notYetSoldInv(getNotYetSold(c.getPlayer().getId())));
                            c.sendPacket(PacketCreator.enableActions());
                        } else {
                            c.sendPacket(PacketCreator.MTSFailBuy());
                        }
                    }
                } catch (SQLException e) {
                    e.printStackTrace();
                    c.sendPacket(PacketCreator.MTSFailBuy());
                }
                break;
            }
            case 17: { //buy from cart
                int id = p.readInt(); // id of the item
                try (Connection con = DatabaseConnection.getConnection();
                        PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "handlePacketSelectMtsItems4"))) {
                    ps.setInt(1, id);
                    ResultSet rs = ps.executeQuery();
                    if (rs.next()) {
                        int price = rs.getInt("price") + 100 + (int) (rs.getInt("price") * 0.1);
                        if (c.getPlayer().getCashShop().getCash(CashShop.NX_PREPAID) >= price) {
                            // 2026-11-30 修复重复入账漏洞：旧实现在 for(Channel) 内，
                            // 卖家在线时其它频道 findCharacterById=null 会各跑一次 DB
                            // 离线 UPDATE，导致按频道数重复打钱（case16 用 alwaysnull
                            // 规避了这个问题，这里对齐同款逻辑）。
                            boolean alwaysnull = true;
                            for (Channel cserv : Server.getInstance().getAllChannels()) {
                                Character victim = cserv.getPlayerStorage().getCharacterById(rs.getInt("seller"));
                                if (victim != null) {
                                    victim.getCashShop().gainCash(CashShop.NX_PREPAID, rs.getInt("price"));
                                    alwaysnull = false;
                                    break; // 卖家只在一个频道，找到即停
                                }
                            }
                            if (alwaysnull) {
                                try (PreparedStatement pse = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "handlePacketSelectCharacters"))) {
                                    pse.setInt(1, rs.getInt("seller"));
                                    ResultSet rse = pse.executeQuery();
                                    if (rse.next()) {
                                        try (PreparedStatement psee = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "handlePacketUpdateAccounts"))) {
                                            psee.setInt(1, rs.getInt("price"));
                                            psee.setInt(2, rse.getInt("accountid"));
                                            psee.executeUpdate();
                                        }
                                    }
                                }
                            }
                            try (PreparedStatement pse = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "handlePacketUpdateMtsItems2"))) {
                                pse.setInt(1, c.getPlayer().getId());
                                pse.setInt(2, id);
                                pse.executeUpdate();
                            }
                            try (PreparedStatement pse = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "handlePacketDeleteMtsCart"))) {
                                pse.setInt(1, id);
                                pse.executeUpdate();
                            }
                            c.getPlayer().getCashShop().gainCash(4, -price);
                            c.sendPacket(getCart(c.getPlayer().getId()));
                            c.enableCSActions();
                            c.sendPacket(PacketCreator.MTSConfirmBuy());
                            c.sendPacket(PacketCreator.showMTSCash(c.getPlayer()));
                            c.sendPacket(PacketCreator.transferInventory(getTransfer(c.getPlayer().getId())));
                            c.sendPacket(PacketCreator.notYetSoldInv(getNotYetSold(c.getPlayer().getId())));
                        } else {
                            c.sendPacket(PacketCreator.MTSFailBuy());
                        }
                    }
                } catch (SQLException e) {
                    e.printStackTrace();
                    c.sendPacket(PacketCreator.MTSFailBuy());
                }
                break;
            }
            default:
                log.warn("Unhandled OP (MTS): {}, packet: {}", op, p);
                break;
            }
        } else {
            c.sendPacket(PacketCreator.showMTSCash(c.getPlayer()));
        }
    }

    public List<MTSItemInfo> getNotYetSold(int cid) {
        List<MTSItemInfo> items = new ArrayList<>();
        try (Connection con = DatabaseConnection.getConnection();
                PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "getNotYetSoldSelectMtsItems"))) {
            ps.setInt(1, cid);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                if (rs.getInt("type") != 1) {
                    Item i = new Item(rs.getInt("itemid"), (byte) 0, (short) rs.getInt("quantity"));
                    i.setOwner(rs.getString("owner"));
                    items.add(new MTSItemInfo(i, rs.getInt("price"), rs.getInt("id"), rs.getInt("seller"), rs.getString("sellername"), rs.getString("sell_ends")));
                } else {
                    Equip equip = new Equip(rs.getInt("itemid"), (byte) rs.getInt("position"), -1);
                    equip.setOwner(rs.getString("owner"));
                    equip.setQuantity((short) 1);
                    equip.setAcc((short) rs.getInt("acc"));
                    equip.setAvoid((short) rs.getInt("avoid"));
                    equip.setDex((short) rs.getInt("dex"));
                    equip.setHands((short) rs.getInt("hands"));
                    equip.setHp((short) rs.getInt("hp"));
                    equip.setInt((short) rs.getInt("int"));
                    equip.setJump((short) rs.getInt("jump"));
                    equip.setVicious((short) rs.getInt("vicious"));
                    equip.setLuk((short) rs.getInt("luk"));
                    equip.setMatk((short) rs.getInt("matk"));
                    equip.setMdef((short) rs.getInt("mdef"));
                    equip.setMp((short) rs.getInt("mp"));
                    equip.setSpeed((short) rs.getInt("speed"));
                    equip.setStr((short) rs.getInt("str"));
                    equip.setWatk((short) rs.getInt("watk"));
                    equip.setWdef((short) rs.getInt("wdef"));
                    equip.setUpgradeSlots((byte) rs.getInt("upgradeslots"));
                    equip.setLevel((byte) rs.getInt("level"));
                    equip.setFlag((short) rs.getInt("flag"));
                    equip.setItemLevel(rs.getByte("itemlevel"));
                    equip.setItemExp(rs.getInt("itemexp"));
                    equip.setRingId(rs.getInt("ringid"));
                    equip.setExpiration(rs.getLong("expiration"));
                    equip.setGiftFrom(rs.getString("giftFrom"));
                    items.add(new MTSItemInfo(equip, rs.getInt("price"), rs.getInt("id"), rs.getInt("seller"), rs.getString("sellername"), rs.getString("sell_ends")));
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return items;
    }

    public Packet getCart(int cid) {
        List<MTSItemInfo> items = new ArrayList<>();
        int pages = 0;
        try (Connection con = DatabaseConnection.getConnection()) {
            try (PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "getCartSelectMtsCart"))) {
                ps.setInt(1, cid);
                ResultSet rs = ps.executeQuery();
                while (rs.next()) {
                    try (PreparedStatement pse = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "getCartSelectMtsItems"))) {
                        pse.setInt(1, rs.getInt("itemid"));
                        ResultSet rse = pse.executeQuery();
                        if (rse.next()) {
                            if (rse.getInt("type") != 1) {
                                Item i = new Item(rse.getInt("itemid"), (short) 0, (short) rse.getInt("quantity"));
                                i.setOwner(rse.getString("owner"));
                                items.add(new MTSItemInfo(i, rse.getInt("price"), rse.getInt("id"),
                                        rse.getInt("seller"), rse.getString("sellername"), rse.getString("sell_ends")));
                            } else {
                                Equip equip = new Equip(rse.getInt("itemid"), (byte) rse.getInt("position"), -1);
                                equip.setOwner(rse.getString("owner"));
                                equip.setQuantity((short) 1);
                                equip.setAcc((short) rse.getInt("acc"));
                                equip.setAvoid((short) rse.getInt("avoid"));
                                equip.setDex((short) rse.getInt("dex"));
                                equip.setHands((short) rse.getInt("hands"));
                                equip.setHp((short) rse.getInt("hp"));
                                equip.setInt((short) rse.getInt("int"));
                                equip.setJump((short) rse.getInt("jump"));
                                equip.setVicious((short) rse.getInt("vicious"));
                                equip.setLuk((short) rse.getInt("luk"));
                                equip.setMatk((short) rse.getInt("matk"));
                                equip.setMdef((short) rse.getInt("mdef"));
                                equip.setMp((short) rse.getInt("mp"));
                                equip.setSpeed((short) rse.getInt("speed"));
                                equip.setStr((short) rse.getInt("str"));
                                equip.setWatk((short) rse.getInt("watk"));
                                equip.setWdef((short) rse.getInt("wdef"));
                                equip.setUpgradeSlots((byte) rse.getInt("upgradeslots"));
                                equip.setLevel((byte) rse.getInt("level"));
                                equip.setItemLevel(rs.getByte("itemlevel"));
                                equip.setItemExp(rs.getInt("itemexp"));
                                equip.setRingId(rs.getInt("ringid"));
                                equip.setFlag((short) rs.getInt("flag"));
                                equip.setExpiration(rs.getLong("expiration"));
                                equip.setGiftFrom(rs.getString("giftFrom"));
                                items.add(new MTSItemInfo(equip, rse.getInt("price"), rse.getInt("id"),
                                        rse.getInt("seller"), rse.getString("sellername"), rse.getString("sell_ends")));
                            }
                        }
                    }
                }
            }
            try (PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "getCartSelectMtsCart2"))) {
                ps.setInt(1, cid);
                ResultSet rs = ps.executeQuery();
                if (rs.next()) {
                    pages = rs.getInt(1) / 16;
                    if (rs.getInt(1) % 16 > 0) {
                        pages += 1;
                    }
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return PacketCreator.sendMTS(items, 4, 0, 0, pages);
    }

    public List<MTSItemInfo> getTransfer(int cid) {
        List<MTSItemInfo> items = new ArrayList<>();
        try (Connection con = DatabaseConnection.getConnection();
                PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(MTSHandler.class, "getTransferSelectMtsItems"))) {
            ps.setInt(1, cid);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                if (rs.getInt("type") != 1) {
                    Item i = new Item(rs.getInt("itemid"), (short) 0, (short) rs.getInt("quantity"));
                    i.setOwner(rs.getString("owner"));
                    items.add(new MTSItemInfo(i, rs.getInt("price"), rs.getInt("id"), rs.getInt("seller"), rs.getString("sellername"), rs.getString("sell_ends")));
                } else {
                    Equip equip = new Equip(rs.getInt("itemid"), (byte) rs.getInt("position"), -1);
                    equip.setOwner(rs.getString("owner"));
                    equip.setQuantity((short) 1);
                    equip.setAcc((short) rs.getInt("acc"));
                    equip.setAvoid((short) rs.getInt("avoid"));
                    equip.setDex((short) rs.getInt("dex"));
                    equip.setHands((short) rs.getInt("hands"));
                    equip.setHp((short) rs.getInt("hp"));
                    equip.setInt((short) rs.getInt("int"));
                    equip.setJump((short) rs.getInt("jump"));
                    equip.setVicious((short) rs.getInt("vicious"));
                    equip.setLuk((short) rs.getInt("luk"));
                    equip.setMatk((short) rs.getInt("matk"));
                    equip.setMdef((short) rs.getInt("mdef"));
                    equip.setMp((short) rs.getInt("mp"));
                    equip.setSpeed((short) rs.getInt("speed"));
                    equip.setStr((short) rs.getInt("str"));
                    equip.setWatk((short) rs.getInt("watk"));
                    equip.setWdef((short) rs.getInt("wdef"));
                    equip.setUpgradeSlots((byte) rs.getInt("upgradeslots"));
                    equip.setLevel((byte) rs.getInt("level"));
                    equip.setItemLevel(rs.getByte("itemlevel"));
                    equip.setItemExp(rs.getInt("itemexp"));
                    equip.setRingId(rs.getInt("ringid"));
                    equip.setFlag((short) rs.getInt("flag"));
                    equip.setExpiration(rs.getLong("expiration"));
                    equip.setGiftFrom(rs.getString("giftFrom"));
                    items.add(new MTSItemInfo(equip, rs.getInt("price"), rs.getInt("id"), rs.getInt("seller"), rs.getString("sellername"), rs.getString("sell_ends")));
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return items;
    }

    private static Packet getMTS(int tab, int type, int page) {
        return listings(tab, type, page, null, null);
    }

    public Packet getMTSSearch(int tab, int type, int cOi, String search, int page) {
        if (cOi == 0) {
            return listings(tab, type, page, search, null);
        }
        String keyword = search.toLowerCase(java.util.Locale.ROOT);
        var ids = new java.util.StringJoiner(",", "[", "]");
        for (Pair<Integer, String> item : ItemInformationProvider.getInstance().getAllItems()) {
            if (item.getRight().toLowerCase(java.util.Locale.ROOT).contains(keyword)) {
                ids.add(item.getLeft().toString());
            }
        }
        return listings(tab, type, page, null, ids.toString());
    }

    private static Packet listings(int tab, int type, int page, String seller, String ids) {
        page = Math.max(0, page);
        var filter = new MtsSearchMapper.Filter(tab, type, seller, ids, page * 16L);
        List<MTSItemInfo> items = new ArrayList<>();
        int pages = 0;
        try (Connection con = DatabaseConnection.getConnection()) {
            var rows = BorrowedMapper.call(con, MtsSearchMapper.class, mapper -> mapper.search(filter));
            for (var row : rows) {
                if (row.getType() != 1) {
                    Item i = new Item(row.getItemId(), (short) 0, (short) row.getQuantity());
                    i.setOwner(row.getOwner());
                    items.add(new MTSItemInfo(i, row.getPrice(), row.getId(), row.getSeller(), row.getSellerName(), row.getSellEnds()));
                } else {
                    Equip equip = new Equip(row.getItemId(), (byte) row.getPosition(), -1);
                    equip.setOwner(row.getOwner());
                    equip.setQuantity((short) 1);
                    equip.setAcc((short) row.getAcc());
                    equip.setAvoid((short) row.getAvoid());
                    equip.setDex((short) row.getDex());
                    equip.setHands((short) row.getHands());
                    equip.setHp((short) row.getHp());
                    equip.setInt((short) row.getIntStat());
                    equip.setJump((short) row.getJump());
                    equip.setVicious((short) row.getVicious());
                    equip.setLuk((short) row.getLuk());
                    equip.setMatk((short) row.getMatk());
                    equip.setMdef((short) row.getMdef());
                    equip.setMp((short) row.getMp());
                    equip.setSpeed((short) row.getSpeed());
                    equip.setStr((short) row.getStr());
                    equip.setWatk((short) row.getWatk());
                    equip.setWdef((short) row.getWdef());
                    equip.setUpgradeSlots((byte) row.getUpgradeSlots());
                    equip.setLevel((byte) row.getLevel());
                    equip.setItemLevel(row.getItemLevel());
                    equip.setItemExp(row.getItemExp());
                    equip.setRingId(row.getRingId());
                    equip.setFlag((short) row.getFlag());
                    equip.setExpiration(row.getExpiration());
                    equip.setGiftFrom(row.getGiftFrom());
                    items.add(new MTSItemInfo(equip, row.getPrice(), row.getId(), row.getSeller(), row.getSellerName(), row.getSellEnds()));
                }
            }
            int count = BorrowedMapper.call(con, MtsSearchMapper.class, mapper -> mapper.count(filter));
            pages = MtsSearchMapper.pages(count);
        } catch (SQLException e) {
            log.error("MTS listing query failed", e);
        }
        return PacketCreator.sendMTS(items, tab, type, page, pages);
    }
}
