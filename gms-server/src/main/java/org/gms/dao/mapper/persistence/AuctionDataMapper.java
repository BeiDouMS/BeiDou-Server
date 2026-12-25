package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.GeneratedId;
import org.gms.dao.model.StoreRow;

@Mapper
public interface AuctionDataMapper {
    List<StoreRow> loadSellingWhereAStatus(@Param("status") int status);
    List<StoreRow> loadQuotesWhereABuyer();
    List<StoreRow> loadSellingByAccountWhereABuyer(@Param("status") int status, @Param("accountid") int accountid);
    List<StoreRow> loadCompleteWhereAAccountid(@Param("accountid") int accountid, @Param("buyeraccid") int buyeraccid);
    List<StoreRow> findByInventoryIdWhereAInventoryitemid(@Param("inventoryitemid") long inventoryitemid);
    List<StoreRow> countSellerSlotsWhereAAccountid(@Param("accountid") int accountid);
    List<StoreRow> countSellerSlotsWhereABuyeraccid(@Param("buyeraccid") int buyeraccid);
    int refreshExpiredUpdateAuctionitems(@Param("status") int status, @Param("buytime") long buytime, @Param("sellreceivetime") long sellreceivetime, @Param("buyreceivetime") long buyreceivetime, @Param("status5") int status5, @Param("expiredate") long expiredate);
    int buyUpdateAuctionitems(@Param("status") int status, @Param("bid") long bid, @Param("buyer") int buyer, @Param("buyeraccid") int buyeraccid, @Param("buyername") String buyername, @Param("buytime") long buytime, @Param("sellreceivetime") long sellreceivetime, @Param("buyreceivetime") long buyreceivetime, @Param("inventoryitemid") long inventoryitemid, @Param("status10") int status10);
    int relistUpdateAuctionitems(@Param("status") int status, @Param("starttime") long starttime, @Param("sellreceivetime") long sellreceivetime, @Param("buyreceivetime") long buyreceivetime, @Param("inventoryitemid") long inventoryitemid, @Param("accountid") int accountid, @Param("status7") int status7);
    int buyCountUpdateAuctionitems(@Param("quantity") int quantity, @Param("status") int status, @Param("inventoryitemid") long inventoryitemid, @Param("status4") int status4, @Param("quantity5") int quantity5);
    int insertRelistHistoryInsertAuctionitems(@Param("type") int type, @Param("characterid") int characterid, @Param("accountid") int accountid, @Param("itemid") int itemid, @Param("inventorytype") int inventorytype, @Param("position") int position, @Param("quantity") int quantity, @Param("owner") String owner, @Param("gmlog") String gmlog, @Param("petid") int petid, @Param("flag") int flag, @Param("expiration") long expiration, @Param("giftfrom") String giftfrom, @Param("uniqueid") int uniqueid, @Param("equiponlyid") int equiponlyid, @Param("espos") int espos, @Param("extended") int extended, @Param("bid") long bid, @Param("meso") long meso, @Param("expiredate") long expiredate, @Param("bargain") boolean bargain, @Param("ownername") String ownername, @Param("buyer") int buyer, @Param("buyeraccid") int buyeraccid, @Param("buyername") String buyername, @Param("buytime") long buytime, @Param("sellreceivetime") long sellreceivetime, @Param("buyreceivetime") long buyreceivetime, @Param("starttime") long starttime, @Param("status") int status, @Param("generated") GeneratedId generated);
    int updateStatusUpdateAuctionitems(@Param("status") long status, @Param("buytime") long buytime, @Param("sellreceivetime") long sellreceivetime, @Param("buyreceivetime") long buyreceivetime, @Param("bid") int bid, @Param("inventoryitemid") long inventoryitemid);
    int insertEquipInsertAuctionequipment(@Param("inventoryitemid") long inventoryitemid, @Param("upgradeslots") int upgradeslots, @Param("level") int level, @Param("str") int str, @Param("dex") int dex, @Param("fieldInt") int fieldInt, @Param("luk") int luk, @Param("hp") int hp, @Param("mp") int mp, @Param("watk") int watk, @Param("matk") int matk, @Param("wdef") int wdef, @Param("mdef") int mdef, @Param("acc") int acc, @Param("avoid") int avoid, @Param("hands") int hands, @Param("speed") int speed, @Param("jump") int jump, @Param("vicious") int vicious, @Param("itemexp") long itemexp, @Param("itemlevel") int itemlevel, @Param("flag") int flag, @Param("potential1") int potential1, @Param("potential2") int potential2, @Param("potential3") int potential3, @Param("bonuspotential1") int bonuspotential1, @Param("bonuspotential2") int bonuspotential2, @Param("bonuspotential3") int bonuspotential3, @Param("potstate") int potstate, @Param("addstate") int addstate, @Param("ringid") int ringid, @Param("limitbreak") long limitbreak, @Param("addlimitpoint") long addlimitpoint, @Param("addlimitnum") int addlimitnum, @Param("spark") int spark, @Param("soul") int soul, @Param("starforce") int starforce, @Param("anvilitemid") int anvilitemid);
}
