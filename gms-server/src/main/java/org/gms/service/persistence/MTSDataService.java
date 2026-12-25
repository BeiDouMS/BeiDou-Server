package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.MTSDataMapper;
import org.gms.dao.model.GeneratedId;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class MTSDataService extends MapperService<MTSDataMapper> {
    @Autowired
    public MTSDataService(MTSDataMapper mapper) {
        super(MTSDataMapper.class, mapper);
    }

    private MTSDataService(Connection connection, boolean owned) {
        super(MTSDataMapper.class, connection, owned);
    }

    public static MTSDataService open() throws SQLException {
        return new MTSDataService(DatabaseConnection.getConnection(), true);
    }

    public static MTSDataService using(Connection connection) {
        return new MTSDataService(connection, false);
    }

    public int handlePacketDeleteMtsItems(int id, int seller) throws SQLException {
        return mapped(m -> m.handlePacketDeleteMtsItems(id, seller));
    }

    public List<StoreRow> handlePacketSelectMtsItems(int seller) throws SQLException {
        return mapped(m -> m.handlePacketSelectMtsItems(seller));
    }

    public int handlePacketInsertMtsItems(int tab, int type, int itemid, int quantity, long expiration, String giftFrom, int seller, int price, String owner, String sellername, String sellEnds) throws SQLException {
        return mapped(m -> m.handlePacketInsertMtsItems(tab, type, itemid, quantity, expiration, giftFrom, seller, price, owner, sellername, sellEnds));
    }

    public int handlePacketInsertMtsItems2(int tab, int type, int itemid, int quantity, long expiration, String giftFrom, int seller, int price, int upgradeslots, int level, int str, int dex, int fieldInt, int luk, int hp, int mp, int watk, int matk, int wdef, int mdef, int acc, int avoid, int hands, int speed, int jump, int locked, String owner, String sellername, String sellEnds, int vicious, int flag, int itemexp, byte itemlevel, int ringid, GeneratedId generated) throws SQLException {
        return mapped(m -> m.handlePacketInsertMtsItems2(tab, type, itemid, quantity, expiration, giftFrom, seller, price, upgradeslots, level, str, dex, fieldInt, luk, hp, mp, watk, matk, wdef, mdef, acc, avoid, hands, speed, jump, locked, owner, sellername, sellEnds, vicious, flag, itemexp, itemlevel, ringid, generated));
    }

    public int handlePacketUpdateMtsItems(int id, int seller) throws SQLException {
        return mapped(m -> m.handlePacketUpdateMtsItems(id, seller));
    }

    public int handlePacketDeleteMtsCart(int itemid) throws SQLException {
        return mapped(m -> m.handlePacketDeleteMtsCart(itemid));
    }

    public List<StoreRow> handlePacketSelectMtsItems2(int seller, int id) throws SQLException {
        return mapped(m -> m.handlePacketSelectMtsItems2(seller, id));
    }

    public List<StoreRow> handlePacketSelectMtsItems3(int id, int seller) throws SQLException {
        return mapped(m -> m.handlePacketSelectMtsItems3(id, seller));
    }

    public List<StoreRow> handlePacketSelectMtsCart(int cid, int itemid) throws SQLException {
        return mapped(m -> m.handlePacketSelectMtsCart(cid, itemid));
    }

    public int handlePacketInsertMtsCart(int cid, int itemid) throws SQLException {
        return mapped(m -> m.handlePacketInsertMtsCart(cid, itemid));
    }

    public int handlePacketDeleteMtsCart2(int itemid, int cid) throws SQLException {
        return mapped(m -> m.handlePacketDeleteMtsCart2(itemid, cid));
    }

    public List<StoreRow> handlePacketSelectMtsItems4(int id) throws SQLException {
        return mapped(m -> m.handlePacketSelectMtsItems4(id));
    }

    public List<StoreRow> handlePacketSelectCharacters(int id) throws SQLException {
        return mapped(m -> m.handlePacketSelectCharacters(id));
    }

    public int handlePacketUpdateAccounts(int value1, int id) throws SQLException {
        return mapped(m -> m.handlePacketUpdateAccounts(value1, id));
    }

    public int handlePacketUpdateMtsItems2(int seller, int id) throws SQLException {
        return mapped(m -> m.handlePacketUpdateMtsItems2(seller, id));
    }

    public List<StoreRow> getNotYetSoldSelectMtsItems(int seller) throws SQLException {
        return mapped(m -> m.getNotYetSoldSelectMtsItems(seller));
    }

    public List<StoreRow> getCartSelectMtsCart(int cid) throws SQLException {
        return mapped(m -> m.getCartSelectMtsCart(cid));
    }

    public List<StoreRow> getCartSelectMtsItems(int id) throws SQLException {
        return mapped(m -> m.getCartSelectMtsItems(id));
    }

    public List<StoreRow> getCartSelectMtsCart2(int cid) throws SQLException {
        return mapped(m -> m.getCartSelectMtsCart2(cid));
    }

    public List<StoreRow> getTransferSelectMtsItems(int seller) throws SQLException {
        return mapped(m -> m.getTransferSelectMtsItems(seller));
    }
}
