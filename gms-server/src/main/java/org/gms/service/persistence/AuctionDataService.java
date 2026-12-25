package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.AuctionDataMapper;
import org.gms.dao.model.GeneratedId;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class AuctionDataService extends MapperService<AuctionDataMapper> {
    @Autowired
    public AuctionDataService(AuctionDataMapper mapper) {
        super(AuctionDataMapper.class, mapper);
    }

    private AuctionDataService(Connection connection, boolean owned) {
        super(AuctionDataMapper.class, connection, owned);
    }

    public static AuctionDataService open() throws SQLException {
        return new AuctionDataService(DatabaseConnection.getConnection(), true);
    }

    public static AuctionDataService using(Connection connection) {
        return new AuctionDataService(connection, false);
    }

    public List<StoreRow> loadSellingWhereAStatus(int status) throws SQLException {
        return mapped(m -> m.loadSellingWhereAStatus(status));
    }

    public List<StoreRow> loadQuotesWhereABuyer() throws SQLException {
        return mapped(m -> m.loadQuotesWhereABuyer());
    }

    public List<StoreRow> loadSellingByAccountWhereABuyer(int status, int accountid) throws SQLException {
        return mapped(m -> m.loadSellingByAccountWhereABuyer(status, accountid));
    }

    public List<StoreRow> loadCompleteWhereAAccountid(int accountid, int buyeraccid) throws SQLException {
        return mapped(m -> m.loadCompleteWhereAAccountid(accountid, buyeraccid));
    }

    public List<StoreRow> findByInventoryIdWhereAInventoryitemid(long inventoryitemid) throws SQLException {
        return mapped(m -> m.findByInventoryIdWhereAInventoryitemid(inventoryitemid));
    }

    public List<StoreRow> countSellerSlotsWhereAAccountid(int accountid) throws SQLException {
        return mapped(m -> m.countSellerSlotsWhereAAccountid(accountid));
    }

    public List<StoreRow> countSellerSlotsWhereABuyeraccid(int buyeraccid) throws SQLException {
        return mapped(m -> m.countSellerSlotsWhereABuyeraccid(buyeraccid));
    }

    public int refreshExpiredUpdateAuctionitems(int status, long buytime, long sellreceivetime, long buyreceivetime, int status5, long expiredate) throws SQLException {
        return mapped(m -> m.refreshExpiredUpdateAuctionitems(status, buytime, sellreceivetime, buyreceivetime, status5, expiredate));
    }

    public int buyUpdateAuctionitems(int status, long bid, int buyer, int buyeraccid, String buyername, long buytime, long sellreceivetime, long buyreceivetime, long inventoryitemid, int status10) throws SQLException {
        return mapped(m -> m.buyUpdateAuctionitems(status, bid, buyer, buyeraccid, buyername, buytime, sellreceivetime, buyreceivetime, inventoryitemid, status10));
    }

    public int relistUpdateAuctionitems(int status, long starttime, long sellreceivetime, long buyreceivetime, long inventoryitemid, int accountid, int status7) throws SQLException {
        return mapped(m -> m.relistUpdateAuctionitems(status, starttime, sellreceivetime, buyreceivetime, inventoryitemid, accountid, status7));
    }

    public int buyCountUpdateAuctionitems(int quantity, int status, long inventoryitemid, int status4, int quantity5) throws SQLException {
        return mapped(m -> m.buyCountUpdateAuctionitems(quantity, status, inventoryitemid, status4, quantity5));
    }

    public int insertRelistHistoryInsertAuctionitems(int type, int characterid, int accountid, int itemid, int inventorytype, int position, int quantity, String owner, String gmlog, int petid, int flag, long expiration, String giftfrom, int uniqueid, int equiponlyid, int espos, int extended, long bid, long meso, long expiredate, boolean bargain, String ownername, int buyer, int buyeraccid, String buyername, long buytime, long sellreceivetime, long buyreceivetime, long starttime, int status, GeneratedId generated) throws SQLException {
        return mapped(m -> m.insertRelistHistoryInsertAuctionitems(type, characterid, accountid, itemid, inventorytype, position, quantity, owner, gmlog, petid, flag, expiration, giftfrom, uniqueid, equiponlyid, espos, extended, bid, meso, expiredate, bargain, ownername, buyer, buyeraccid, buyername, buytime, sellreceivetime, buyreceivetime, starttime, status, generated));
    }

    public int updateStatusUpdateAuctionitems(long status, long buytime, long sellreceivetime, long buyreceivetime, int bid, long inventoryitemid) throws SQLException {
        return mapped(m -> m.updateStatusUpdateAuctionitems(status, buytime, sellreceivetime, buyreceivetime, bid, inventoryitemid));
    }

    public int insertEquipInsertAuctionequipment(long inventoryitemid, int upgradeslots, int level, int str, int dex, int fieldInt, int luk, int hp, int mp, int watk, int matk, int wdef, int mdef, int acc, int avoid, int hands, int speed, int jump, int vicious, long itemexp, int itemlevel, int flag, int potential1, int potential2, int potential3, int bonuspotential1, int bonuspotential2, int bonuspotential3, int potstate, int addstate, int ringid, long limitbreak, long addlimitpoint, int addlimitnum, int spark, int soul, int starforce, int anvilitemid) throws SQLException {
        return mapped(m -> m.insertEquipInsertAuctionequipment(inventoryitemid, upgradeslots, level, str, dex, fieldInt, luk, hp, mp, watk, matk, wdef, mdef, acc, avoid, hands, speed, jump, vicious, itemexp, itemlevel, flag, potential1, potential2, potential3, bonuspotential1, bonuspotential2, bonuspotential3, potstate, addstate, ringid, limitbreak, addlimitpoint, addlimitnum, spark, soul, starforce, anvilitemid));
    }
}
