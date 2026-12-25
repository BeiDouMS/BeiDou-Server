package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Param;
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

    long total(@Param("query") String query);

    List<Batch> batches(@Param("query") String query, @Param("offset") long offset, @Param("size") int size);

    // 与礼包编辑共用同一个版本表达式；外层严格限制可见的选项字段。
    List<Bag> options(@Param("query") String query);

    void reserve(@Param("admin") int admin, @Param("requestId") String requestId, @Param("hash") String hash);

    Reservation receipt(@Param("admin") int admin, @Param("requestId") String requestId);

    int finish(@Param("admin") int admin, @Param("requestId") String requestId, @Param("batchId") long batchId);

    int add(CdkBatchDO batch);

    // 与既有兑换协议一致，每张卡是 20 位大写十六进制。由数据库逐行生成，SQL 和绑定参数均不含明文卡号。
    int generate(@Param("id") long id, @Param("count") int count);

    Counts lock(@Param("id") long id);

    Integer expected(@Param("id") long id);

    int size(@Param("id") long id);

    List<Code> codes(@Param("id") long id, @Param("offset") long offset, @Param("size") int size);

    boolean used(@Param("id") long id);

    int removeCodes(@Param("id") long id);

    int removeBatch(@Param("id") long id);
}
