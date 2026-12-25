package org.gms.dao.mapper;

import lombok.Data;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.gms.dao.entity.GiftBagDO;

import java.util.List;

/** 复用旧礼包表。DATETIME 以游戏服墙上时间读写，不经浏览器的本地时区转换。 */
public interface GiftBagAdminMapper {
    @Data
    class Bag {
        private Long id;
        private String name;
        private String remark;
        private String rewardJson;
        private int exchangeMode;
        private String exchangeStart;
        private String exchangeEnd;
        private int sponsorPrice;
        private int enabled;
        private String revision;
        private long batches;
        private long products;
        private long published;
    }

    // 旧表时间精度为秒。版本同时覆盖全部可变字段，识别同秒内旧站和新版的并发更新。
    String FIELDS = """
            b.id,b.name,b.remark,b.reward_json AS rewardJson,b.exchange_mode AS exchangeMode,
            DATE_FORMAT(b.exchange_start,'%Y-%m-%d %H:%i:%s') AS exchangeStart,
            DATE_FORMAT(b.exchange_end,'%Y-%m-%d %H:%i:%s') AS exchangeEnd,
            b.sponsor_price AS sponsorPrice,b.enabled,
            SHA2(JSON_ARRAY(b.id,b.name,b.remark,b.reward_json,b.exchange_mode,b.exchange_start,
                            b.exchange_end,b.sponsor_price,b.enabled,b.update_time),256) AS revision
            """;
    String FILTER = """
            FROM xy_gift_bag WHERE (#{search}='' OR LOCATE(#{search},name)>0 OR CAST(id AS CHAR)=#{search})
              AND (#{enabled} IS NULL OR enabled=#{enabled})
            """;

    @Select("SELECT COUNT(*) " + FILTER)
    long count(@Param("search") String search, @Param("enabled") Integer enabled);

    // 两个引用表仅按当前页聚合一次，不为每一条礼包各发一次查询。
    @Select("WITH bags AS (SELECT * " + FILTER + """
              ORDER BY id DESC LIMIT #{size} OFFSET #{offset})
            SELECT
            """ + FIELDS + """
                  ,COALESCE(c.batches,0) AS batches,COALESCE(p.products,0) AS products,
                   COALESCE(p.published,0) AS published
            FROM bags b
            LEFT JOIN (SELECT gift_bag_id,COUNT(*) AS batches FROM xy_cdk_batch
                       WHERE gift_bag_id IN (SELECT id FROM bags) GROUP BY gift_bag_id) c ON c.gift_bag_id=b.id
            LEFT JOIN (SELECT gift_bag_id,COUNT(*) AS products,SUM(enabled=1) AS published FROM portal_product
                       WHERE gift_bag_id IN (SELECT id FROM bags) GROUP BY gift_bag_id) p ON p.gift_bag_id=b.id
            ORDER BY b.id DESC
            """)
    List<Bag> list(@Param("search") String search, @Param("enabled") Integer enabled,
                   @Param("offset") long offset, @Param("size") int size);

    @Select("SELECT " + FIELDS + " FROM xy_gift_bag b WHERE b.id=#{id} FOR UPDATE")
    Bag lock(@Param("id") long id);

    @Select("""
            SELECT id,name,remark,reward_json AS rewardJson,exchange_mode AS exchangeMode,
                   exchange_start AS exchangeStart,exchange_end AS exchangeEnd,sponsor_price AS sponsorPrice,
                   enabled,create_by AS createBy,create_time AS createTime,update_time AS updateTime
              FROM xy_gift_bag WHERE id=#{id}
            """)
    GiftBagDO legacyResult(@Param("id") long id);

    // 旧表没有唯一名称索引。串行化新旧站的名称检查及写入，不用范围锁扫描整个礼包表。
    @Select("SELECT role_key FROM bd_admin_role WHERE role_key='root' FOR UPDATE")
    String lockNames();

    @Select("SELECT COUNT(*) FROM xy_gift_bag WHERE name=#{name} AND id!=#{exclude}")
    long duplicates(@Param("name") String name, @Param("exclude") long exclude);

    @Select("""
            SELECT EXISTS(SELECT 1 FROM xy_cdk_batch WHERE gift_bag_id=#{id})
                OR EXISTS(SELECT 1 FROM portal_product WHERE gift_bag_id=#{id}
                             AND (#{includeDrafts} OR enabled=1))
            """)
    boolean linked(@Param("id") long id, @Param("includeDrafts") boolean includeDrafts);

    @Insert("""
            INSERT INTO xy_gift_bag(name,remark,reward_json,exchange_mode,exchange_start,exchange_end,
                                    sponsor_price,enabled,create_by,create_time,update_time)
            VALUES (#{bag.name},#{bag.remark},#{bag.rewardJson},#{bag.exchangeMode},#{bag.exchangeStart},
                    #{bag.exchangeEnd},#{bag.sponsorPrice},0,#{actor},NOW(),NOW())
            """)
    @Options(useGeneratedKeys = true, keyProperty = "bag.id")
    int create(@Param("bag") Bag bag, @Param("actor") String actor);

    @Update("""
            UPDATE xy_gift_bag SET name=#{name},remark=#{remark},reward_json=#{rewardJson},
                 exchange_mode=#{exchangeMode},exchange_start=#{exchangeStart},exchange_end=#{exchangeEnd},
                 sponsor_price=#{sponsorPrice},update_time=NOW() WHERE id=#{id}
            """)
    int edit(Bag bag);

    @Update("UPDATE xy_gift_bag SET enabled=#{enabled},update_time=NOW() WHERE id=#{id}")
    int toggle(@Param("id") long id, @Param("enabled") int enabled);

    @Delete("DELETE FROM xy_gift_bag WHERE id=#{id}")
    int remove(@Param("id") long id);
}
