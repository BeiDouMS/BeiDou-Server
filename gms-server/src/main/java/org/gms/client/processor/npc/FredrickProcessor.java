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

import org.gms.dao.JdbcStatements;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Stat;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ItemFactory;
import org.gms.client.inventory.manipulator.DropCapacity;
import org.gms.net.server.Server;
import org.gms.net.server.world.World;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.server.maps.HiredMerchant;
import org.gms.service.NoteService;
import org.gms.util.DatabaseConnection;
import org.gms.util.PacketCreator;
import org.gms.util.Pair;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;

import static java.util.concurrent.TimeUnit.DAYS;

/**
 * @author RonanLana - synchronization of Fredrick modules and operation results
 */
public class FredrickProcessor {
    private static final Logger log = LoggerFactory.getLogger(FredrickProcessor.class);
    private static final int[] dailyReminders = new int[]{2, 5, 10, 15, 30, 60, 90, Integer.MAX_VALUE};

    private final NoteService noteService;

    public FredrickProcessor(NoteService noteService) {
        this.noteService = noteService;
    }

    static byte checkBalance(long wallet, long net) {
        if (net > 0 && wallet > Long.MAX_VALUE - net) return 0x1F;
        if (net == Long.MIN_VALUE || (net < 0 && wallet < -net)) return 0x21;
        return 0;
    }

    static long prorate(long amount, int days) {
        int percent = 100 - Math.clamp(days, 0, 100);
        return (amount / 100) * percent + (amount % 100) * percent / 100;
    }

    public static long netMeso(Connection con, int cid, long amount, boolean lock) throws SQLException {
        String sql = JdbcStatements.sql(FredrickProcessor.class, "netMesoSelectFredstorage") + (lock ? JdbcStatements.sql(FredrickProcessor.class, "netMesoForUpdate") : "");
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, cid);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return amount;
                Timestamp since = rs.getTimestamp(1);
                if (since == null) throw new SQLException();
                return prorate(amount, timestampElapsedDays(since, System.currentTimeMillis()));
            }
        }
    }

    public static int timestampElapsedDays(Timestamp then, long timeNow) {
        return (int) ((timeNow - then.getTime()) / DAYS.toMillis(1));
    }

    private static String fredrickReminderMessage(int daynotes) {
        String msg;

        if (daynotes < 4) {
            msg = "您好，亲爱的顾客! 我是弗兰德里, 雇佣商人工会的主席. 您的店铺已经关闭" + dailyReminders[daynotes] + " 天了. 请到自由市场入口找我取回存储的物品.";
        } else {
            msg = "您好，亲爱的顾客! 我是弗兰德里, 雇佣商人工会的主席. 您的店铺已经关闭 " + dailyReminders[daynotes] + " 天了. 在我们撤走之前，请考虑索回这些物品";
        }

        return msg;
    }

    public static void removeFredrickLog(int cid) {
        try (Connection con = DatabaseConnection.getConnection()) {
            removeFredrickLog(con, cid);
        } catch (SQLException sqle) {
            sqle.printStackTrace();
        }
    }

    private static void removeFredrickLog(Connection con, int cid) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(FredrickProcessor.class, "removeFredrickLogDeleteFredstorage"))) {
            ps.setInt(1, cid);
            ps.executeUpdate();
        }
    }

    public static void insertFredrickLog(int cid) {
        try (Connection con = DatabaseConnection.getConnection()) {

            removeFredrickLog(con, cid);
            try (PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(FredrickProcessor.class, "insertFredrickLogInsertFredstorage"))) {
                ps.setInt(1, cid);
                ps.setTimestamp(2, new Timestamp(System.currentTimeMillis()));
                ps.executeUpdate();
            }
        } catch (SQLException sqle) {
            sqle.printStackTrace();
        }
    }

    private static void removeFredrickReminders(List<Pair<Integer, Integer>> expiredCids) {
        List<String> expiredCnames = new LinkedList<>();
        for (Pair<Integer, Integer> id : expiredCids) {
            String name = Character.getNameById(id.getLeft());
            if (name != null) {
                expiredCnames.add(name);
            }
        }

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(FredrickProcessor.class, "removeFredrickRemindersDeleteNotes"))) {
            ps.setString(1, "FREDRICK");

            for (String cname : expiredCnames) {
                ps.setString(2, cname);
                ps.executeBatch();
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public void runFredrickSchedule() {
        try (Connection con = DatabaseConnection.getConnection()) {
            List<Pair<Integer, Integer>> expiredCids = new LinkedList<>();
            List<Pair<Pair<Integer, String>, Integer>> notifCids = new LinkedList<>();
            try (PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(FredrickProcessor.class, "runFredrickScheduleSelectFredstorage"));
                 ResultSet rs = ps.executeQuery()) {
                long curTime = System.currentTimeMillis();

                while (rs.next()) {
                    int cid = rs.getInt("cid");
                    int world = rs.getInt("world");
                    Timestamp ts = rs.getTimestamp("timestamp");
                    int daynotes = Math.min(dailyReminders.length - 1, rs.getInt("daynotes"));

                    int elapsedDays = timestampElapsedDays(ts, curTime);
                    if (elapsedDays > 100) {
                        expiredCids.add(new Pair<>(cid, world));
                    } else {
                        int notifDay = dailyReminders[daynotes];

                        if (elapsedDays >= notifDay) {
                            do {
                                daynotes++;
                                notifDay = dailyReminders[daynotes];
                            } while (elapsedDays >= notifDay);

                            Timestamp logoutTs = rs.getTimestamp("lastLogoutTime");
                            int inactivityDays = timestampElapsedDays(logoutTs, curTime);

                            if (inactivityDays < 7 || daynotes >= dailyReminders.length - 1) {  // don't spam inactive players
                                String name = rs.getString("name");
                                notifCids.add(new Pair<>(new Pair<>(cid, name), daynotes));
                            }
                        }
                    }
                }

            }

            if (!expiredCids.isEmpty()) {
                try (PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(FredrickProcessor.class, "runFredrickScheduleDeleteInventoryitems"))) {
                    ps.setInt(1, ItemFactory.MERCHANT.getValue());

                    for (Pair<Integer, Integer> cid : expiredCids) {
                        ps.setInt(2, cid.getLeft());
                        ps.addBatch();
                    }

                    ps.executeBatch();
                }

                try (PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(FredrickProcessor.class, "runFredrickScheduleUpdateCharacters"))) {
                    for (Pair<Integer, Integer> cid : expiredCids) {
                        ps.setInt(1, cid.getLeft());
                        ps.addBatch();

                        World wserv = Server.getInstance().getWorld(cid.getRight());
                        if (wserv != null) {
                            Character chr = wserv.getPlayerStorage().getCharacterById(cid.getLeft());
                            if (chr != null) {
                                chr.setMerchantMeso(0);
                            }
                        }
                    }

                    ps.executeBatch();
                }

                removeFredrickReminders(expiredCids);

                try (PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(FredrickProcessor.class, "removeFredrickLogDeleteFredstorage"))) {
                    for (Pair<Integer, Integer> cid : expiredCids) {
                        ps.setInt(1, cid.getLeft());
                        ps.addBatch();
                    }

                    ps.executeBatch();
                }
            }

            if (!notifCids.isEmpty()) {
                try (PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(FredrickProcessor.class, "runFredrickScheduleUpdateFredstorage"))) {
                    for (Pair<Pair<Integer, String>, Integer> cid : notifCids) {
                        ps.setInt(1, cid.getRight());
                        ps.setInt(2, cid.getLeft().getLeft());
                        ps.addBatch();

                        String msg = fredrickReminderMessage(cid.getRight() - 1);
                        noteService.sendNormal(msg, "FREDRICK", cid.getLeft().getRight());
                    }

                    ps.executeBatch();
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    // 每次保存货架均重建库存行。用行号和组数验证打开后未被重写/清理，不能只核对总件数。
    record Row(long id, int bundles, int petId) {
    }

    static List<Row> manifest(Connection con, int cid, boolean lock) throws SQLException {
        String sql = JdbcStatements.sql(FredrickProcessor.class, "manifestSelectInventoryitems") + (lock ? JdbcStatements.sql(FredrickProcessor.class, "netMesoForUpdate") : "");
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, ItemFactory.MERCHANT.getValue());
            ps.setInt(2, cid);
            List<Row> result = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int bundles = rs.getInt(2);
                    int quantity = rs.getInt(3);
                    int type = rs.getInt(4);
                    int petId = rs.getInt(5);
                    if (rs.wasNull()) petId = -1;
                    long total = (long) bundles * quantity;
                    if (bundles <= 0 || quantity <= 0 || total > Short.MAX_VALUE || type < 1 || type > 5
                            || ((type == 1 || petId != -1) && total != 1)) throw new SQLException();
                    result.add(new Row(rs.getLong(1), bundles, petId));
                }
            }
            return result;
        }
    }

    public static final class Claim {
        private final int cid;
        private final long gross;
        private final long net;
        private final long wallet;
        private final List<Row> rows;
        private final InventoryTransfer transfer;

        Claim(Character chr, long net, List<Row> rows, InventoryTransfer transfer) {
            cid = chr.getId();
            gross = chr.getMerchantMeso();
            wallet = chr.getMeso();
            this.net = net;
            this.rows = List.copyOf(rows);
            this.transfer = transfer;
        }

        public long net() {
            return net;
        }

        public InventoryTransfer transfer() {
            return transfer;
        }

        public boolean matches(Character chr) {
            return chr.getId() == cid && chr.getMerchantMeso() == gross && !chr.hasMerchant()
                    && chr.getHiredMerchant() == null && chr.getMeso() == wallet
                    && (!rows.isEmpty() || gross != 0) && checkBalance(wallet, net) == 0;
        }

        public void write(Connection con, Character chr) throws SQLException {
            if (!matches(chr) || !transfer.valid() || !rows.equals(manifest(con, cid, true))) throw new SQLException();
            try (PreparedStatement ps = con.prepareStatement(
                    JdbcStatements.sql(FredrickProcessor.class, "writeSelectCharacters"))) {
                ps.setInt(1, cid);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next() || rs.getLong(1) != gross || rs.getBoolean(2)) throw new SQLException();
                }
            }
            if (netMeso(con, cid, gross, true) != net) throw new SQLException();
            try (PreparedStatement ps = con.prepareStatement(
                    JdbcStatements.sql(FredrickProcessor.class, "writeDeleteInventoryitems"))) {
                ps.setInt(1, ItemFactory.MERCHANT.getValue());
                ps.setInt(2, cid);
                if (ps.executeUpdate() != rows.size()) throw new SQLException();
            }
            try (PreparedStatement ps = con.prepareStatement(
                    JdbcStatements.sql(FredrickProcessor.class, "writeUpdateCharacters"))) {
                ps.setLong(1, Math.addExact(wallet, net));
                ps.setInt(2, cid);
                ps.executeUpdate();
            }
            removeFredrickLog(con, cid);
        }

    }

    public void fredrickRetrieveItems(Client c) {     // thanks Gustav for pointing out the dupe on Fredrick handling
        if (c.tryacquireClient()) {
            try {
                Character chr = c.getPlayer();

                // Dupe guard: while a hired merchant is open (or being set up), the listed items live both in the
                // in-memory items list and in the DB (type=6). Allowing a retrieve here would delete the DB copy
                // and return it to the inventory while the in-memory copy stays on the shelf, so the same item can
                // be claimed twice (via takeItemBack / closeShop saveItems). The disconnect-recovery path
                // (HiredMerchantRequest) closes the store first and sets hasMerchant=false, so it is unaffected.
                HiredMerchant active = c.getWorldServer().getHiredMerchant(chr.getId());
                if (chr.hasMerchant() || chr.getHiredMerchant() != null || (active != null && active.isOwner(chr))) {
                    chr.dropMessage(1, "Please close your hired merchant before retrieving stored items.");
                    chr.sendPacket(PacketCreator.enableActions());
                    return;
                }

                try {
                    List<Row> rows;
                    long net;
                    try (Connection con = DatabaseConnection.getConnection()) {
                        rows = manifest(con, chr.getId(), false);
                        net = netMeso(con, chr.getId(), chr.getMerchantMeso(), false);
                    }
                    List<Pair<Item, InventoryType>> items = ItemFactory.MERCHANT.loadItems(chr.getId(), false);
                    if (items.size() != rows.size() || (items.isEmpty() && chr.getMerchantMeso() == 0)) {
                        chr.sendPacket(PacketCreator.enableActions());
                        return;
                    }
                    List<Item> incoming = items.stream().map(Pair::getLeft).toList();
                    if (!rows.stream().map(Row::petId).sorted().toList()
                            .equals(incoming.stream().map(Item::getPetId).sorted().toList())) {
                        chr.sendPacket(PacketCreator.fredrickMessage((byte) 0x22));
                        return;
                    }
                    List<DropCapacity.Placement> plan = DropCapacity.plan(c, incoming);
                    if (plan == null) {
                        boolean unique = chr.canHoldUniques(incoming.stream().map(Item::getItemId).toList());
                        chr.sendPacket(PacketCreator.fredrickMessage((byte) (unique ? 0x22 : 0x20)));
                        return;
                    }
                    byte response = checkBalance(chr.getMeso(), net);
                    if (response != 0) {
                        chr.sendPacket(PacketCreator.fredrickMessage(response));
                        return;
                    }
                    InventoryTransfer transfer = InventoryTransfer.receive(plan);
                    if (transfer == null) {
                        chr.sendPacket(PacketCreator.fredrickMessage((byte) 0x22));
                        return;
                    }
                    Claim claim = new Claim(chr, net, rows, transfer);
                    if (!chr.saveCharToDB(true, claim)) {
                        if (!chr.requiresMerchantReload()) chr.sendPacket(PacketCreator.enableActions());
                        return;
                    }
                    claim.transfer().notifyPlayer(chr);
                    chr.updateSingleStat(Stat.MESO, chr.getMeso());
                    chr.sendPacket(PacketCreator.fredrickMessage((byte) 0x1E));
                } catch (SQLException ex) {
                    chr.sendPacket(PacketCreator.enableActions());
                }
            } finally {
                Character current = c.getPlayer();
                c.releaseClient();
                if (current != null && current.requiresMerchantReload()) c.closeSession();
            }
        }
    }
}
