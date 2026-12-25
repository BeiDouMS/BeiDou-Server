package org.gms.dao.mapper;

import lombok.Data;
import org.apache.ibatis.annotations.Param;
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

    long count(@Param("search") String search, @Param("enabled") Integer enabled);

    // 两个引用表仅按当前页聚合一次，不为每一条礼包各发一次查询。
    List<Bag> list(@Param("search") String search, @Param("enabled") Integer enabled,
                   @Param("offset") long offset, @Param("size") int size);

    Bag lock(@Param("id") long id);

    GiftBagDO legacyResult(@Param("id") long id);

    // 旧表没有唯一名称索引。串行化新旧站的名称检查及写入，不用范围锁扫描整个礼包表。
    String lockNames();

    long duplicates(@Param("name") String name, @Param("exclude") long exclude);

    boolean linked(@Param("id") long id, @Param("includeDrafts") boolean includeDrafts);

    int create(@Param("bag") Bag bag, @Param("actor") String actor);

    int edit(Bag bag);

    int toggle(@Param("id") long id, @Param("enabled") int enabled);

    int remove(@Param("id") long id);
}
