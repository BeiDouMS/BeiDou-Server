package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.gms.dao.entity.CdkBatchDO;
import org.gms.dao.entity.CdkCodeDO;
import org.gms.dao.entity.CharacterSponsorDO;
import org.gms.dao.entity.GiftBagDO;
import org.gms.portal.commerce.Commerce.Parcel;

import java.util.List;

/** 游戏和门户共用的锁定读取，避免普通快照读覆盖刚提交的余额或卡次。 */
public interface CommerceGameMapper {
    @Select("SELECT loggedin FROM accounts WHERE id=#{id} AND banned=0 FOR UPDATE")
    Integer lockAccount(@Param("id") int id);

    @Select("SELECT id FROM characters WHERE accountid=#{owner}")
    List<Integer> characterIds(@Param("owner") int owner);

    @Select("SELECT name FROM characters WHERE id=#{cid} AND accountid=#{owner} FOR UPDATE")
    String lockCharacter(@Param("owner") int owner, @Param("cid") int cid);

    String SPONSOR = """
            SELECT id,character_id AS characterId,total_sponsor AS totalSponsor,
                   spendable_sponsor AS spendableSponsor,create_time AS createTime,update_time AS updateTime
              FROM xy_character_sponsor WHERE character_id=#{cid}
            """;

    @Select(SPONSOR)
    CharacterSponsorDO sponsor(@Param("cid") int cid);

    @Select(SPONSOR + " FOR UPDATE")
    CharacterSponsorDO lockSponsor(@Param("cid") int cid);

    @Insert("""
            INSERT INTO xy_character_sponsor(character_id,total_sponsor,spendable_sponsor,create_time,update_time)
            VALUES(#{cid},0,0,NOW(),NOW()) ON DUPLICATE KEY UPDATE character_id=character_id
            """)
    void ensureSponsor(@Param("cid") int cid);

    @Select("SELECT batch_id FROM xy_cdk_code WHERE code=#{code}")
    Long batchId(@Param("code") String code);

    @Select("""
            SELECT id,batch_id AS batchId,status,exchange_count AS exchangeCount,max_exchange AS maxExchange
              FROM xy_cdk_code WHERE code=#{code} FOR UPDATE
            """)
    CdkCodeDO lockCode(@Param("code") String code);

    @Select("""
            SELECT id,batch_name AS batchName,recharge_amount AS rechargeAmount,reward_json AS rewardJson,
                   gift_bag_id AS giftBagId,used_count AS usedCount,exchange_start AS exchangeStart,
                   exchange_end AS exchangeEnd,enabled
              FROM xy_cdk_batch WHERE id=#{id} FOR UPDATE
            """)
    CdkBatchDO lockBatch(@Param("id") long id);

    @Update("""
            UPDATE xy_cdk_code SET status=IF(exchange_count+1>=max_exchange,1,0),
                   exchange_count=exchange_count+1,character_id=#{cid},character_name=#{name},
                   exchange_time=NOW(),exchange_ip=#{ip}
             WHERE id=#{id} AND status=0 AND exchange_count<max_exchange
            """)
    int takeCode(@Param("id") long id, @Param("cid") int cid, @Param("name") String name, @Param("ip") String ip);

    @Update("""
            UPDATE xy_cdk_batch SET used_count=used_count+1
             WHERE id=#{id} AND enabled=1 AND (exchange_start IS NULL OR exchange_start<=NOW())
             AND (exchange_end IS NULL OR exchange_end>=NOW())
            """)
    int takeBatch(@Param("id") long id);

    @Insert("""
            INSERT INTO xy_cdk_exchange_log(code_id,character_id,account_id,recharge_amount,reward_json,
                   result,fail_reason,exchange_time)
            VALUES(#{codeId},#{cid},#{owner},#{amount},#{snapshot},1,'',NOW())
            """)
    int recordRedemption(@Param("codeId") long codeId, @Param("cid") int cid, @Param("owner") int owner,
                         @Param("amount") int amount, @Param("snapshot") String snapshot);

    @Select("""
            SELECT id,enabled,reward_json AS rewardJson,exchange_mode AS exchangeMode,
                   exchange_start AS exchangeStart,exchange_end AS exchangeEnd
              FROM xy_gift_bag WHERE id=#{id} FOR UPDATE
            """)
    GiftBagDO lockBag(@Param("id") long id);

    @Insert("""
            INSERT INTO xy_sponsor_ledger(account_id,account_name,character_id,character_name,amount,
                   balance_after,source,ref_id,create_time)
            SELECT a.id,a.name,c.id,c.name,#{amount},#{total},#{source},#{ref},NOW()
              FROM accounts a JOIN characters c ON c.accountid=a.id
             WHERE a.id=#{owner} AND c.id=#{cid}
            """)
    int recordSponsor(@Param("owner") int owner, @Param("cid") int cid, @Param("amount") int amount,
                      @Param("total") int total, @Param("source") String source, @Param("ref") String ref);

    @Insert("""
            INSERT INTO xy_sponsor_audit(account_id,character_id,action,amount,detail,operator,create_time)
            VALUES(#{owner},#{cid},#{action},#{amount},#{ref},#{operator},NOW())
            """)
    int sponsorAudit(@Param("owner") int owner, @Param("cid") int cid, @Param("action") String action,
                     @Param("amount") int amount, @Param("ref") String ref, @Param("operator") String operator);

    @Select("""
            SELECT extend_value FROM extend_value
             WHERE extend_id=CAST(#{cid} AS CHAR) AND extend_type=21 AND extend_name='super_monthcard_expire'
            """)
    String membership(@Param("cid") int cid);

    @Select("""
            SELECT extend_value FROM extend_value
             WHERE extend_id=CAST(#{cid} AS CHAR) AND extend_type=#{type} AND extend_name=#{key} FOR UPDATE
            """)
    String lockExtension(@Param("cid") int cid, @Param("type") int type, @Param("key") String key);

    @Insert("""
            INSERT INTO extend_value(extend_id,extend_type,extend_name,extend_value,create_time)
            VALUES(#{cid},#{type},#{key},#{value},NOW())
            ON DUPLICATE KEY UPDATE extend_value=#{value},update_time=NOW()
            """)
    void extension(@Param("cid") int cid, @Param("type") int type, @Param("key") String key,
                   @Param("value") String value);

    @Update("""
            UPDATE accounts SET nxCredit=COALESCE(nxCredit,0)+#{nx},maplePoint=COALESCE(maplePoint,0)+#{maple}
             WHERE id=#{owner} AND loggedin=0 AND banned=0
               AND COALESCE(nxCredit,0)<=2147483647-#{nx} AND COALESCE(maplePoint,0)<=2147483647-#{maple}
            """)
    int addCash(@Param("owner") int owner, @Param("nx") int nx, @Param("maple") int maple);

    @Insert("""
            INSERT INTO dueypackages(ReceiverId,SenderName,Mesos,TimeStamp,Message,Type,Checked)
            VALUES(#{characterId},'BeiDou',#{mesos},NOW(),#{orderNo},1,1)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "PackageId")
    int parcel(Parcel parcel);

    @Select("SELECT COUNT(*) FROM inventoryitems WHERE type=9 AND characterid=#{id} AND itemid=#{item} AND quantity=#{quantity}")
    int parcelItem(@Param("id") int id, @Param("item") int item, @Param("quantity") int quantity);
}
