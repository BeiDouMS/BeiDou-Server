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

import org.gms.dao.model.GeneratedId;
import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.MTSDataService;
import org.gms.service.MtsPurchaseService;
import org.gms.service.MtsInventorySettlement;
import org.gms.util.I18nUtil;
import org.gms.service.ItemContainerVersion;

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
import org.gms.server.CashShop;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.server.ItemInformationProvider;
import org.gms.server.MTSItemInfo;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.MtsSearchMapper;
import org.gms.util.PacketCreator;
import org.gms.util.Pair;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

public final class MTSHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(MTSHandler.class);

    private static void freezeInventory(Client client) {
        client.getPlayer().requireInventoryReload();
        if (client.isSessionActive()) client.closeSession();
    }

    private static void restoreOrReload(Client client, Item item) {
        if (!InventoryManipulator.addFromDrop(client, item, false)) freezeInventory(client);
    }

    private static boolean receiveEquipment(Client c, Connection con, int listing, Equip item) {
        Character chr = c.getPlayer();
        synchronized (chr) {
            return InventoryTransfer.withLocks(List.of(chr.getInventory(InventoryType.EQUIP)), () -> {
                var plan = DropCapacity.plan(c, List.of(item));
                var transfer = plan == null ? null : InventoryTransfer.receive(plan);
                var incoming = new ArrayList<Pair<Item, InventoryType>>();
                if (transfer == null || !transfer.project(incoming) || incoming.size() != 1) return false;
                Item target = incoming.getFirst().getLeft();
                try {
                    var versions = new ItemContainerVersion.Batch();
                    con.setAutoCommit(false);
                    try {
                        if (MTSDataService.using(con).handlePacketDeleteMtsItems(listing, chr.getId()) != 1) throw new SQLException("Stale market listing");
                        ItemMarket.MTS.deliver(con, listing, chr.getId(), target,
                                chr.getInventory(InventoryType.EQUIP).storeVersion(), versions);
                    } catch (SQLException | RuntimeException | Error failure) {
                        con.rollback();
                        throw failure;
                    }
                    // 提交响应丢失时不能继续使用旧内存，也不能持锁等待第二条连接。
                    try {
                        con.commit();
                        versions.committed();
                        if (!transfer.apply(() -> true)) throw new IllegalStateException("Market slot changed under lock");
                    } catch (SQLException | RuntimeException | Error uncertain) {
                        freezeInventory(c);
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

    record ListingRequest(int itemId, short slot, short original, short quantity, int price, boolean equipment) {}

    /** 普通物品头含格内原数量，尾部为本次出售数量。先检查完整 int，再窄化到格号和数量。 */
    static ListingRequest readListing(InPacket p) {
        if (p.available() < 14) return null;
        byte kind = p.readByte();
        int itemId = p.readInt();
        boolean equip = kind == 1;
        if (equip ? itemId < 1_000_000 || itemId >= 2_000_000
                : kind != 2 || !MtsInventorySettlement.ordinary(itemId)) return null;
        p.skip(9);
        if (p.available() < (equip ? 34 : 4)) return null;
        short original = 1;
        if (equip) p.skip(32);
        else original = p.readShort();
        short ownerLength = p.readShort();
        boolean rechargeable = ItemConstants.isRechargeable(itemId);
        int extra = equip ? 32 : rechargeable ? 10 : 2;
        if (original <= 0 || ownerLength < 0 || p.available() < ownerLength + extra + 12) return null;
        p.skip(ownerLength + extra);
        int slot = p.readInt();
        int requested = p.readInt();
        int amount = equip || rechargeable ? original : requested;
        int price = p.readInt();
        if (slot <= 0 || slot > Short.MAX_VALUE || amount <= 0 || amount > original
                || MtsPurchaseService.cost(price) < 0) return null;
        return new ListingRequest(itemId, (short) slot, original, (short) amount, price, equip);
    }

    private static void refreshListed(Client c, CashShop shop) {
        c.sendPacket(PacketCreator.MTSConfirmSell());
        c.sendPacket(getMTS(shop, 1, 0, 0));
        c.enableCSActions();
        c.sendPacket(PacketCreator.transferInventory(getTransfer(c.getPlayer().getId())));
        c.sendPacket(PacketCreator.notYetSoldInv(getNotYetSold(c.getPlayer().getId())));
    }

    private static void closeFrozen(Client c, Character player) {
        if (player.requiresMerchantReload() && c.isSessionActive()) c.closeSession();
    }

    private static void changeListing(Client c, int id, boolean cancel) {
        try {
            MtsInventorySettlement.changeListing(c, id, cancel);
        } catch (SQLException failure) {
            log.warn(I18nUtil.getLogMessage("GameStore.failure"), "MTS.changeListing", failure.getSQLState(), failure);
        }
    }

    @Override
    public void handlePacket(InPacket p, Client c) {
        CashShop shop = c.getPlayer().getCashShop();
        if (!shop.isMts() || c.getPlayer().requiresMerchantReload()) {
            return;
        }
        if (p.available() > 0) {
            byte op = p.readByte();
            switch (op) {
            case 2: { //put item up for sale
                var request = readListing(p);
                if (request == null) {
                    c.enableCSActions();
                    return;
                }
                short slot = request.slot(), quantity = request.quantity();
                int itemid = request.itemId(), price = request.price();
                if (!request.equipment()) {
                    Character player = c.getPlayer();
                    try {
                        if (MtsInventorySettlement.list(c, itemid, slot, request.original(), quantity, price) > 0) {
                            refreshListed(c, shop);
                        } else if (!player.requiresMerchantReload()) {
                            c.enableCSActions();
                        }
                    } finally {
                        closeFrozen(c, player);
                    }
                    return;
                }
                InventoryType invType = InventoryType.EQUIP;
                // 先查挂单数，不过10才继续（避免扣完物品后再回滚）
                int currentListings;
                try (var store = MTSDataService.open()) {
                    StoreRow rs = StoreRow.first(store.handlePacketSelectMtsItems(c.getPlayer().getId()));
                    currentListings = (rs != null) ? rs.getInt(1) : 0;
                } catch (SQLException e) {
                    e.printStackTrace();
                    return;
                }
                if (currentListings >= MtsInventorySettlement.MAX_LISTINGS) {
                    c.getPlayer().dropMessage(1, "You already have 10 items up for auction!");
                    c.sendPacket(getMTS(shop, 1, 0, 0));
                    c.sendPacket(PacketCreator.transferInventory(getTransfer(c.getPlayer().getId())));
                    c.sendPacket(PacketCreator.notYetSoldInv(getNotYetSold(c.getPlayer().getId())));
                    return;
                }

                Inventory inv = c.getPlayer().getInventory(invType);
                inv.lockInventory();
                Item i;
                try {
                    Item checkItem = inv.getItem(slot);
                    if (!(checkItem instanceof Equip) || checkItem.getItemId() != itemid || checkItem.getQuantity() != 1) {
                        return;
                    }
                    if (c.getPlayer().getMeso() < 5000) {
                        return;
                    }
                    i = checkItem.copyForTransfer();
                    InventoryManipulator.removeFromSlot(c, invType, slot, quantity, false);
                } finally {
                    inv.unlockInventory();
                }
                if (i != null) {
                    boolean committingEquipment = false;
                    try (var store = MTSDataService.open()) {
                        LocalDate now = LocalDate.now();
                        LocalDate sellEnd = now.plusDays(7);
                        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");
                        String date = sellEnd.format(formatter);

                        Equip equip = (Equip) i;
                        store.connection().setAutoCommit(false);
                        try {
                            var generatedPse = new GeneratedId();

                             // thanks Jefe for noticing missing itemlevel labels

                            if (store.handlePacketInsertMtsItems2(1, invType.getType(), equip.getItemId(), quantity, equip.getExpiration(), equip.getGiftFrom(), c.getPlayer().getId(), price, equip.getUpgradeSlots(), equip.getLevel(), equip.getStr(), equip.getDex(), equip.getInt(), equip.getLuk(), equip.getHp(), equip.getMp(), equip.getWatk(), equip.getMatk(), equip.getWdef(), equip.getMdef(), equip.getAcc(), equip.getAvoid(), equip.getHands(), equip.getSpeed(), equip.getJump(), 0, equip.getOwner(), c.getPlayer().getName(), date, equip.getVicious(), equip.getFlag(), equip.getItemExp(), equip.getItemLevel(), equip.getRingId(), generatedPse) != 1) throw new SQLException("MTS listing failed");
                            {
                                if (generatedPse.getValue() == null) throw new SQLException("MTS listing missing");
                                ItemMarket.MTS.hold(store.connection(), generatedPse.required(), c.getPlayer().getId(), equip);
                            }
                            committingEquipment = true;
                            store.connection().commit();
                        } catch (SQLException | RuntimeException | Error failure) {
                            store.connection().rollback();
                            throw failure;
                        }
                    } catch (SQLException e) {
                        if (committingEquipment) {
                            // 提交回执丢失时先用新连接核对持有链，不能盲目补发一份。
                            try (var store = MTSDataService.open()) {
                                if (ItemMarket.MTS.stillHeldBySource(store.connection(), i)) {
                                    restoreOrReload(c, i);
                                    return;
                                }
                            } catch (SQLException unknown) {
                                log.error("MTS equipment settlement requires verification", unknown);
                                freezeInventory(c);
                                return;
                            }
                        } else {
                            restoreOrReload(c, i);
                            return;
                        }
                    }
                    c.getPlayer().gainMeso(-5000, false);
                    refreshListed(c, shop);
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
                    c.sendPacket(getCart(c.getPlayer()));
                } else if (tab == c.getPlayer().getCurrentTab() && type == c.getPlayer().getCurrentType() && c.getPlayer().getSearch() != null) {
                    c.sendPacket(getMTSSearch(shop, tab, type, c.getPlayer().getCi(), c.getPlayer().getSearch(), page));
                } else {
                    c.getPlayer().setSearch(null);
                    c.sendPacket(getMTS(shop, tab, type, page));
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
                c.sendPacket(getMTSSearch(shop, tab, type, ci, search, c.getPlayer().getCurrentPage()));
                c.sendPacket(PacketCreator.showMTSCash(c.getPlayer()));
                c.sendPacket(PacketCreator.transferInventory(getTransfer(c.getPlayer().getId())));
                c.sendPacket(PacketCreator.notYetSoldInv(getNotYetSold(c.getPlayer().getId())));
                break;
            }
            case 7: { //cancel sale
                if (p.available() < Integer.BYTES) return;
                changeListing(c, p.readInt(), true);
                c.enableCSActions();
                c.sendPacket(getMTS(shop, c.getPlayer().getCurrentTab(), c.getPlayer().getCurrentType(),
                        c.getPlayer().getCurrentPage()));
                c.sendPacket(PacketCreator.notYetSoldInv(getNotYetSold(c.getPlayer().getId())));
                c.sendPacket(PacketCreator.transferInventory(getTransfer(c.getPlayer().getId())));
                break;
            }
            case 8: { // 领取已购买或撤回的挂单
                if (p.available() < Integer.BYTES) return;
                int id = p.readInt();
                if (id <= 0) return;
                Character player = c.getPlayer();
                try {
                    StoreRow row;
                    MtsInventorySettlement.Delivery delivery = null;
                    try (var store = MTSDataService.open()) {
                        row = store.transfer(player.getId(), id, false);
                        if (row != null && row.getInt("type") == 1) {
                            StoreRow rs = row;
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
                            ItemMarket.MTS.restore(equip, ItemMarket.MTS.find(store.connection(), id, equip.getItemId()));

                            if (receiveEquipment(c, store.connection(), id, equip)) {
                                delivery = new MtsInventorySettlement.Delivery(1, equip.getPosition());
                            }
                        }
                    }
                    // 普通物品的领取使用角色存档连接，预读连接必须先归还连接池。
                    if (row != null && row.getInt("type") != 1) delivery = MtsInventorySettlement.claim(c, row);
                    if (player.requiresMerchantReload()) return;
                    c.enableCSActions();
                    if (delivery != null) {
                        c.sendPacket(getCart(player));
                        c.sendPacket(getMTS(shop, player.getCurrentTab(), player.getCurrentType(), player.getCurrentPage()));
                        c.sendPacket(PacketCreator.MTSConfirmTransfer(delivery.quantity(), delivery.slot()));
                    }
                    c.sendPacket(PacketCreator.transferInventory(getTransfer(player.getId())));
                } catch (SQLException failure) {
                    log.warn(I18nUtil.getLogMessage("GameStore.failure"), "MTS.transfer", failure.getSQLState(), failure);
                    if (!player.requiresMerchantReload()) c.enableCSActions();
                } finally {
                    closeFrozen(c, player);
                }
                break;
            }
            case 9: { // add to cart
                if (p.available() < Integer.BYTES) return;
                changeListing(c, p.readInt(), false);
                c.sendPacket(getMTS(shop, c.getPlayer().getCurrentTab(), c.getPlayer().getCurrentType(), c.getPlayer().getCurrentPage()));
                c.enableCSActions();
                c.sendPacket(PacketCreator.enableActions());
                c.sendPacket(PacketCreator.transferInventory(getTransfer(c.getPlayer().getId())));
                c.sendPacket(PacketCreator.notYetSoldInv(getNotYetSold(c.getPlayer().getId())));
                break;
            }
            case 10: { //delete from cart
                int id = p.readInt(); // id of the item
                try (var store = MTSDataService.open()) {
                    store.handlePacketDeleteMtsCart2(id, c.getPlayer().getId());
                } catch (SQLException e) {
                    e.printStackTrace();
                }
                c.sendPacket(getCart(c.getPlayer()));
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
            case 16: // 直购
            case 17: { // 购物车
                boolean cart = op == 17;
                if (p.available() < Integer.BYTES || !MtsPurchaseService.purchase(c, p.readInt(), cart)) {
                    if (c.isSessionActive()) c.sendPacket(PacketCreator.MTSFailBuy());
                    break;
                }
                c.enableCSActions();
                if (cart) {
                    c.sendPacket(getCart(c.getPlayer()));
                } else {
                    c.sendPacket(getMTS(shop, c.getPlayer().getCurrentTab(), c.getPlayer().getCurrentType(),
                            c.getPlayer().getCurrentPage()));
                }
                c.sendPacket(PacketCreator.MTSConfirmBuy());
                c.sendPacket(PacketCreator.showMTSCash(c.getPlayer()));
                c.sendPacket(PacketCreator.transferInventory(getTransfer(c.getPlayer().getId())));
                c.sendPacket(PacketCreator.notYetSoldInv(getNotYetSold(c.getPlayer().getId())));
                if (!cart) c.sendPacket(PacketCreator.enableActions());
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

    private static Item stack(StoreRow row) throws SQLException {
        Item item = new Item(row.getInt("itemid"), (short) 0, row.getShort("quantity"));
        item.setOwner(row.getString("owner"));
        item.setFlag(row.getShort("flag"));
        item.setExpiration(row.getLong("expiration"));
        item.setGiftFrom(row.getString("giftFrom"));
        return item;
    }

    public static List<MTSItemInfo> getNotYetSold(int cid) {
        List<MTSItemInfo> items = new ArrayList<>();
        try (var store = MTSDataService.open()) {
            for (StoreRow rs : store.getNotYetSoldSelectMtsItems(cid)) {
                if (rs.getInt("type") != 1) {
                    Item i = stack(rs);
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

    private Packet getCart(Character player) {
        int cid = player.getId();
        List<MTSItemInfo> items = new ArrayList<>();
        int pages = 0;
        try (var store = MTSDataService.open()) {
            {
                for (StoreRow rs : store.getCartSelectMtsCart(cid)) {
                    {
                        StoreRow rse = StoreRow.first(store.getCartSelectMtsItems(rs.getInt("itemid")));
                        if (rse != null) {
                            if (rse.getInt("type") != 1) {
                                Item i = stack(rse);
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
                                equip.setItemLevel(rse.getByte("itemlevel"));
                                equip.setItemExp(rse.getInt("itemexp"));
                                equip.setRingId(rse.getInt("ringid"));
                                equip.setFlag((short) rse.getInt("flag"));
                                equip.setExpiration(rse.getLong("expiration"));
                                equip.setGiftFrom(rse.getString("giftFrom"));
                                items.add(new MTSItemInfo(equip, rse.getInt("price"), rse.getInt("id"),
                                        rse.getInt("seller"), rse.getString("sellername"), rse.getString("sell_ends")));
                            }
                        }
                    }
                }
            }
            {
                StoreRow rs = StoreRow.first(store.getCartSelectMtsCart2(cid));
                if (rs != null) {
                    pages = rs.getInt(1) / 16;
                    if (rs.getInt(1) % 16 > 0) {
                        pages += 1;
                    }
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        Packet result = PacketCreator.sendMTS(items, 4, 0, 0, pages);
        player.getCashShop().rememberOffers(items, true);
        return result;
    }

    public static List<MTSItemInfo> getTransfer(int cid) {
        List<MTSItemInfo> items = new ArrayList<>();
        try (var store = MTSDataService.open()) {
            for (StoreRow rs : store.getTransferSelectMtsItems(cid)) {
                if (rs.getInt("type") != 1) {
                    Item i = stack(rs);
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

    static Packet getMTS(CashShop shop, int tab, int type, int page) {
        return listings(shop, tab, type, page, null, null);
    }

    private Packet getMTSSearch(CashShop shop, int tab, int type, int cOi, String search, int page) {
        if (cOi == 0) {
            return listings(shop, tab, type, page, search, null);
        }
        String keyword = search.toLowerCase(java.util.Locale.ROOT);
        var ids = new java.util.StringJoiner(",", "[", "]");
        for (Pair<Integer, String> item : ItemInformationProvider.getInstance().getAllItems()) {
            if (item.getRight().toLowerCase(java.util.Locale.ROOT).contains(keyword)) {
                ids.add(item.getLeft().toString());
            }
        }
        return listings(shop, tab, type, page, null, ids.toString());
    }

    private static Packet listings(CashShop shop, int tab, int type, int page, String seller, String ids) {
        page = Math.max(0, page);
        var filter = new MtsSearchMapper.Filter(tab, type, seller, ids, page * 16L);
        List<MTSItemInfo> items = new ArrayList<>();
        int pages = 0;
        try (var store = MTSDataService.open()) {
            var rows = BorrowedMapper.call(store.connection(), MtsSearchMapper.class, mapper -> mapper.search(filter));
            for (var row : rows) {
                if (row.getType() != 1) {
                    Item i = new Item(row.getItemId(), (short) 0, (short) row.getQuantity());
                    i.setOwner(row.getOwner());
                    i.setFlag((short) row.getFlag());
                    i.setExpiration(row.getExpiration());
                    i.setGiftFrom(row.getGiftFrom());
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
            int count = BorrowedMapper.call(store.connection(), MtsSearchMapper.class, mapper -> mapper.count(filter));
            pages = MtsSearchMapper.pages(count);
        } catch (SQLException e) {
            log.error("MTS listing query failed", e);
        }
        Packet result = PacketCreator.sendMTS(items, tab, type, page, pages);
        shop.rememberOffers(items, false);
        return result;
    }
}
