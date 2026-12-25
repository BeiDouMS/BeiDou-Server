package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.GeneratedId;
import org.gms.dao.model.StoreRow;

@Mapper
public interface MTSDataMapper {
    int handlePacketDeleteMtsItems(@Param("id") int id, @Param("seller") int seller);
    List<StoreRow> handlePacketSelectMtsItems(@Param("seller") int seller);
    int handlePacketInsertMtsItems(@Param("tab") int tab, @Param("type") int type, @Param("itemid") int itemid, @Param("quantity") int quantity, @Param("expiration") long expiration, @Param("giftFrom") String giftFrom, @Param("seller") int seller, @Param("price") int price, @Param("owner") String owner, @Param("sellername") String sellername, @Param("sellEnds") String sellEnds);
    int handlePacketInsertMtsItems2(@Param("tab") int tab, @Param("type") int type, @Param("itemid") int itemid, @Param("quantity") int quantity, @Param("expiration") long expiration, @Param("giftFrom") String giftFrom, @Param("seller") int seller, @Param("price") int price, @Param("upgradeslots") int upgradeslots, @Param("level") int level, @Param("str") int str, @Param("dex") int dex, @Param("fieldInt") int fieldInt, @Param("luk") int luk, @Param("hp") int hp, @Param("mp") int mp, @Param("watk") int watk, @Param("matk") int matk, @Param("wdef") int wdef, @Param("mdef") int mdef, @Param("acc") int acc, @Param("avoid") int avoid, @Param("hands") int hands, @Param("speed") int speed, @Param("jump") int jump, @Param("locked") int locked, @Param("owner") String owner, @Param("sellername") String sellername, @Param("sellEnds") String sellEnds, @Param("vicious") int vicious, @Param("flag") int flag, @Param("itemexp") int itemexp, @Param("itemlevel") byte itemlevel, @Param("ringid") int ringid, @Param("generated") GeneratedId generated);
    int handlePacketUpdateMtsItems(@Param("id") int id, @Param("seller") int seller);
    int handlePacketDeleteMtsCart(@Param("itemid") int itemid);
    List<StoreRow> handlePacketSelectMtsItems2(@Param("seller") int seller, @Param("id") int id);
    List<StoreRow> handlePacketSelectMtsItems3(@Param("id") int id, @Param("seller") int seller);
    List<StoreRow> handlePacketSelectMtsCart(@Param("cid") int cid, @Param("itemid") int itemid);
    int handlePacketInsertMtsCart(@Param("cid") int cid, @Param("itemid") int itemid);
    int handlePacketDeleteMtsCart2(@Param("itemid") int itemid, @Param("cid") int cid);
    List<StoreRow> handlePacketSelectMtsItems4(@Param("id") int id);
    List<StoreRow> handlePacketSelectCharacters(@Param("id") int id);
    int handlePacketUpdateAccounts(@Param("value1") int value1, @Param("id") int id);
    int handlePacketUpdateMtsItems2(@Param("seller") int seller, @Param("id") int id);
    List<StoreRow> getNotYetSoldSelectMtsItems(@Param("seller") int seller);
    List<StoreRow> getCartSelectMtsCart(@Param("cid") int cid);
    List<StoreRow> getCartSelectMtsItems(@Param("id") int id);
    List<StoreRow> getCartSelectMtsCart2(@Param("cid") int cid);
    List<StoreRow> getTransferSelectMtsItems(@Param("seller") int seller);
}
