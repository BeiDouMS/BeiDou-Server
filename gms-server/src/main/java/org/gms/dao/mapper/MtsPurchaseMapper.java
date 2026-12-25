package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 挂单的原始报价来自服务端上次实际发送的列表。原协议只回传挂单编号。 */
@Mapper
public interface MtsPurchaseMapper {
    record Offer(int id, int seller, int itemId, int quantity, int price) {}
    record Wallet(int account, int loggedIn, int prepaid, long version, int credit, int points) {}
    record Receipt(String request, int buyer, int buyerCharacter, int seller, Offer offer,
                   int cost, int buyerBefore, int sellerBefore, long buyerVersion, long sellerVersion,
                   boolean cart) {}

    Wallet load(@Param("id") int id);
    Wallet lock(@Param("id") int id);
    Integer owner(@Param("cid") int cid);
    Integer lockOwner(@Param("cid") int cid);
    Integer lockCart(@Param("id") int id, @Param("cid") int cid);
    int transfer(@Param("offer") Offer offer, @Param("cid") int cid,
                 @Param("today") String today, @Param("now") long now);
    int adjust(@Param("wallet") Wallet wallet, @Param("after") int after);
    int removeCarts(@Param("id") int id);
    int record(@Param("r") Receipt receipt);
    Integer confirmed(@Param("id") int id, @Param("request") String request);
}
