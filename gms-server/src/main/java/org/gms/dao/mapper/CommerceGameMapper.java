package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Param;
import org.gms.dao.entity.CdkBatchDO;
import org.gms.dao.entity.CdkCodeDO;
import org.gms.dao.entity.CharacterSponsorDO;
import org.gms.dao.entity.GiftBagDO;
import org.gms.portal.commerce.Commerce.Parcel;

import java.util.List;

/** 游戏和门户共用的锁定读取，避免普通快照读覆盖刚提交的余额或卡次。 */
public interface CommerceGameMapper {
    Integer lockAccount(@Param("id") int id);

    List<Integer> characterIds(@Param("owner") int owner);

    String lockCharacter(@Param("owner") int owner, @Param("cid") int cid);

    CharacterSponsorDO sponsor(@Param("cid") int cid);

    CharacterSponsorDO lockSponsor(@Param("cid") int cid);

    void ensureSponsor(@Param("cid") int cid);

    Long batchId(@Param("code") String code);

    CdkCodeDO lockCode(@Param("code") String code);

    CdkBatchDO lockBatch(@Param("id") long id);

    int takeCode(@Param("id") long id, @Param("cid") int cid, @Param("name") String name, @Param("ip") String ip);

    int takeBatch(@Param("id") long id);

    int recordRedemption(@Param("codeId") long codeId, @Param("cid") int cid, @Param("owner") int owner,
                         @Param("amount") int amount, @Param("snapshot") String snapshot);

    GiftBagDO lockBag(@Param("id") long id);

    int recordSponsor(@Param("owner") int owner, @Param("cid") int cid, @Param("amount") int amount,
                      @Param("total") int total, @Param("source") String source, @Param("ref") String ref);

    int sponsorAudit(@Param("owner") int owner, @Param("cid") int cid, @Param("action") String action,
                     @Param("amount") int amount, @Param("ref") String ref, @Param("operator") String operator);

    String membership(@Param("cid") int cid);

    String lockExtension(@Param("cid") int cid, @Param("type") int type, @Param("key") String key);

    void extension(@Param("cid") int cid, @Param("type") int type, @Param("key") String key,
                   @Param("value") String value);

    int addCash(@Param("owner") int owner, @Param("nx") int nx, @Param("maple") int maple);

    int parcel(Parcel parcel);

    int parcelItem(@Param("id") int id, @Param("item") int item, @Param("quantity") int quantity);
}
