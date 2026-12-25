package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.gms.portal.commerce.Commerce.Audit;
import org.gms.portal.commerce.Commerce.Product;
import org.gms.portal.commerce.Commerce.Summary;
import org.gms.portal.commerce.Commerce.Trade;

import java.util.List;

/** 交易目录、订单和不可覆盖的发货凭据。所有查询值都由 MyBatis 绑定。 */
public interface CommerceMapper {
    String PRODUCT = """
            SELECT id,kind,title,description,price,amount,duration_days AS durationDays,
                   gift_bag_id AS giftBagId,reward_hash AS rewardHash,enabled,version
              FROM portal_product
            """;

    @Select(PRODUCT + """
        WHERE #{admin} OR (enabled=1 AND (gift_bag_id IS NULL OR EXISTS (
            SELECT 1 FROM xy_gift_bag b WHERE b.id=portal_product.gift_bag_id AND b.enabled=1
              AND (b.exchange_mode=1 OR (b.exchange_mode=2 AND b.exchange_start < b.exchange_end
                AND CURRENT_TIMESTAMP(3) BETWEEN b.exchange_start AND b.exchange_end))
        ))) ORDER BY id
        """)
    List<Product> products(@Param("admin") boolean admin);

    @Select(PRODUCT + " WHERE id=#{id} FOR UPDATE")
    Product lockProduct(@Param("id") long id);

    @Insert("""
            INSERT INTO portal_product(kind,title,description,price,amount,duration_days,gift_bag_id,reward_hash,enabled)
            VALUES(#{kind},#{title},#{description},#{price},#{amount},#{durationDays},#{giftBagId},#{rewardHash},#{enabled})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertProduct(Product product);

    @Update("""
            UPDATE portal_product SET title=#{title},description=#{description},price=#{price},amount=#{amount},
                   duration_days=#{durationDays},gift_bag_id=#{giftBagId},reward_hash=#{rewardHash},enabled=#{enabled},
                   version=version+1
             WHERE id=#{id} AND kind=#{kind} AND version=#{version}
            """)
    int editProduct(Product product);

    String TRADE = """
            SELECT t.order_no AS orderNo,t.account_id AS accountId,t.character_id AS characterId,
                   t.request_key AS requestKey,t.fingerprint,t.kind,t.product_id AS productId,
                   t.product_version AS productVersion,t.title,t.price,t.amount,t.duration_days AS durationDays,
                   t.gift_bag_id AS giftBagId,t.grant_key AS grantKey,t.status,t.payment_ref AS paymentRef,
                   t.received_by AS receivedBy,t.reviewed_by AS reviewedBy,t.reason,
                   t.created_at AS createdAt,t.updated_at AS updatedAt,d.package_ids AS packageIds
              FROM portal_trade t LEFT JOIN portal_delivery d ON d.order_no=t.order_no
            """;

    @Select(TRADE + " WHERE t.order_no=#{no} AND (#{owner} IS NULL OR t.account_id=#{owner}) FOR UPDATE")
    Trade lock(@Param("no") String no, @Param("owner") Integer owner);

    // 调用方已持有账号行锁，重试只需读取已提交快照，避免与订单发货的锁序相反。
    @Select(TRADE + " WHERE t.account_id=#{owner} AND t.request_key=#{key}")
    Trade byKey(@Param("owner") int owner, @Param("key") String key);

    String FILTER = """
             <where>
               <if test="owner != null">AND t.account_id=#{owner}</if>
               <if test="cid != null">AND t.character_id=#{cid}</if>
               <if test="status != null">AND t.status=#{status}</if>
               <if test="no != null">AND t.order_no=#{no}</if>
             </where>
            """;

    @Select("<script>" + TRADE + FILTER + " ORDER BY t.created_at DESC,t.order_no DESC LIMIT #{size} OFFSET #{offset}</script>")
    List<Trade> trades(@Param("owner") Integer owner, @Param("cid") Integer cid, @Param("status") String status,
                       @Param("no") String no, @Param("size") int size, @Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) FROM portal_trade t " + FILTER + "</script>")
    long count(@Param("owner") Integer owner, @Param("cid") Integer cid, @Param("status") String status,
               @Param("no") String no);

    @Insert("""
            INSERT INTO portal_trade(order_no,account_id,character_id,request_key,fingerprint,kind,
                   product_id,product_version,title,price,amount,duration_days,gift_bag_id,grant_key,status)
            VALUES(#{orderNo},#{accountId},#{characterId},#{requestKey},#{fingerprint},#{kind},
                   #{productId},#{productVersion},#{title},#{price},#{amount},#{durationDays},#{giftBagId},#{grantKey},#{status})
            """)
    int insertTrade(Trade trade);

    @Update("""
            UPDATE portal_trade SET status=#{next},reason=#{reason},payment_ref=#{trade.paymentRef},
                   received_by=#{trade.receivedBy},reviewed_by=#{trade.reviewedBy}
             WHERE order_no=#{trade.orderNo} AND status=#{trade.status}
            """)
    int move(@Param("trade") Trade trade, @Param("next") String next, @Param("reason") String reason);

    @Insert("""
            INSERT INTO portal_delivery(order_no,reward_json,package_ids,balance_after,membership_until)
            VALUES(#{no},#{json},#{packages},#{balance},#{until})
            """)
    int receipt(@Param("no") String no, @Param("json") String json, @Param("packages") String packages,
                @Param("balance") int balance, @Param("until") Long until);

    @Insert("""
            INSERT INTO portal_trade_audit(target,action,actor,detail)
            VALUES(#{target},#{action},#{actor},#{detail})
            """)
    int audit(@Param("target") String target, @Param("action") String action, @Param("actor") String actor,
              @Param("detail") String detail);

    @Select("""
            SELECT action,actor,detail,created_at AS createdAt FROM portal_trade_audit
             WHERE target=#{target} ORDER BY id
            """)
    List<Audit> history(@Param("target") String target);

    @Select("""
            SELECT status,COUNT(*) AS count,SUM(amount) AS amount,SUM(price) AS price
              FROM portal_trade WHERE kind='TOPUP' GROUP BY status ORDER BY status
            """)
    List<Summary> reconciliation();

    @Select("SELECT id FROM accounts WHERE name=#{name} AND webadmin=1 AND banned=0")
    Integer administrator(@Param("name") String name);
}
