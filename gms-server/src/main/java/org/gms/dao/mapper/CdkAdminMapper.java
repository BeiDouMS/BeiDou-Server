package org.gms.dao.mapper;

import org.apache.ibatis.annotations.*;
import org.gms.dao.entity.CdkBatchDO;

import java.util.List;

/** 列表只读批次元数据。唯一返回明文的方法供单独授权的明细和导出接口使用。 */
public interface CdkAdminMapper {
    record Batch(String id, String batchName, int rechargeAmount, String giftBagId, int totalCount, int usedCount,
                 int maxExchange, String remark, String exchangeStart, String exchangeEnd,
                 int enabled, String createBy, String createTime) {}
    record Bag(String id, String name, int exchangeMode, String exchangeStart, String exchangeEnd, String revision) {}
    record Code(String id, String code, int exchangeCount, int maxExchange, int status) {
        @Override public String toString() { return "Code[id=" + id + "]"; }
    }
    record Reservation(String payloadHash, Long batchId) {}
    record Counts(int totalCount, int usedCount) {}

    @Select("SELECT COUNT(*) FROM xy_cdk_batch WHERE LOCATE(#{query},batch_name)>0")
    long total(@Param("query") String query);

    @Select("""
        SELECT CAST(id AS CHAR) AS id,batch_name AS batchName,recharge_amount AS rechargeAmount,
               CAST(COALESCE(gift_bag_id,0) AS CHAR) AS giftBagId,total_count AS totalCount,
               used_count AS usedCount,max_exchange AS maxExchange,remark,
               CAST(exchange_start AS CHAR) AS exchangeStart,CAST(exchange_end AS CHAR) AS exchangeEnd,
               enabled,create_by AS createBy,CAST(create_time AS CHAR) AS createTime
          FROM xy_cdk_batch WHERE LOCATE(#{query},batch_name)>0
         ORDER BY xy_cdk_batch.id DESC LIMIT #{size} OFFSET #{offset}
        """)
    List<Batch> batches(@Param("query") String query, @Param("offset") long offset, @Param("size") int size);

    // 与礼包编辑共用同一个版本表达式；外层严格限制可见的选项字段。
    @Select("WITH cdk_bag_choices AS (SELECT " + GiftBagAdminMapper.FIELDS + """
          FROM xy_gift_bag b WHERE b.enabled=1 AND (b.exchange_mode=1 OR (b.exchange_mode=2
               AND b.exchange_start<b.exchange_end AND b.exchange_end>NOW()))
               AND (LOCATE(#{query},b.name)>0 OR CAST(b.id AS CHAR)=#{query})
         ORDER BY (CAST(b.id AS CHAR)=#{query}) DESC,b.id DESC LIMIT 100)
        SELECT CAST(o.id AS CHAR) AS id,o.name,o.exchangeMode,o.exchangeStart,o.exchangeEnd,o.revision
          FROM cdk_bag_choices o ORDER BY (CAST(o.id AS CHAR)=#{query}) DESC,o.id DESC
        """)
    List<Bag> options(@Param("query") String query);

    @Insert("""
        INSERT INTO bd_cdk_create (admin_id,request_id,payload_hash) VALUES (#{admin},#{requestId},#{hash})
        ON DUPLICATE KEY UPDATE request_id=request_id
        """)
    void reserve(@Param("admin") int admin, @Param("requestId") String requestId, @Param("hash") String hash);

    @Select("""
        SELECT payload_hash AS payloadHash,batch_id AS batchId FROM bd_cdk_create
         WHERE admin_id=#{admin} AND request_id=#{requestId} FOR UPDATE
        """)
    Reservation receipt(@Param("admin") int admin, @Param("requestId") String requestId);

    @Update("""
        UPDATE bd_cdk_create SET batch_id=#{batchId}
         WHERE admin_id=#{admin} AND request_id=#{requestId} AND batch_id IS NULL
        """)
    int finish(@Param("admin") int admin, @Param("requestId") String requestId, @Param("batchId") long batchId);

    @Insert("""
        INSERT INTO xy_cdk_batch(batch_name,recharge_amount,gift_bag_id,reward_json,total_count,used_count,
                                 max_exchange,remark,exchange_start,exchange_end,enabled,create_by,create_time)
        VALUES (#{batchName},#{rechargeAmount},#{giftBagId},#{rewardJson},#{totalCount},0,#{maxExchange},
                #{remark},#{exchangeStart},#{exchangeEnd},1,#{createBy},NOW())
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int add(CdkBatchDO batch);

    // 与既有兑换协议一致，每张卡是 20 位大写十六进制。由数据库逐行生成，SQL 和绑定参数均不含明文卡号。
    @Insert("""
        INSERT INTO xy_cdk_code(batch_id,code,max_exchange,remark,create_time)
        WITH RECURSIVE ticks(n) AS (
            SELECT 1 UNION ALL SELECT n+1 FROM ticks WHERE n < #{count}
        )
        SELECT b.id,HEX(RANDOM_BYTES(10)),b.max_exchange,b.remark,NOW()
          FROM ticks CROSS JOIN xy_cdk_batch b WHERE b.id=#{id}
        """)
    int generate(@Param("id") long id, @Param("count") int count);

    @Select("SELECT total_count AS totalCount,used_count AS usedCount FROM xy_cdk_batch WHERE id=#{id} FOR UPDATE")
    Counts lock(@Param("id") long id);

    @Select("SELECT total_count FROM xy_cdk_batch WHERE id=#{id}")
    Integer expected(@Param("id") long id);

    @Select("SELECT COUNT(*) FROM xy_cdk_code WHERE batch_id=#{id}")
    int size(@Param("id") long id);

    @Select("""
        SELECT CAST(id AS CHAR) AS id,code,exchange_count AS exchangeCount,max_exchange AS maxExchange,status
          FROM xy_cdk_code WHERE batch_id=#{id} ORDER BY xy_cdk_code.id LIMIT #{size} OFFSET #{offset}
        """)
    @Options(useCache = false)
    List<Code> codes(@Param("id") long id, @Param("offset") long offset, @Param("size") int size);

    @Select("""
        SELECT EXISTS(SELECT 1 FROM xy_cdk_code WHERE batch_id=#{id} AND
                (exchange_count>0 OR status=1 OR character_id IS NOT NULL OR exchange_time IS NOT NULL))
            OR EXISTS(SELECT 1 FROM xy_cdk_exchange_log l INNER JOIN xy_cdk_code c ON c.id=l.code_id
                       WHERE c.batch_id=#{id} AND l.result=1)
        """)
    boolean used(@Param("id") long id);

    @Delete("DELETE FROM xy_cdk_code WHERE batch_id=#{id} AND exchange_count=0 AND status<>1")
    int removeCodes(@Param("id") long id);

    @Delete("DELETE FROM xy_cdk_batch WHERE id=#{id} AND used_count=0")
    int removeBatch(@Param("id") long id);
}
