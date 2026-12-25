package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Param;
import org.gms.portal.commerce.Commerce.Audit;
import org.gms.portal.commerce.Commerce.Product;
import org.gms.portal.commerce.Commerce.Summary;
import org.gms.portal.commerce.Commerce.Trade;

import java.util.List;

/** 交易目录、订单和不可覆盖的发货凭据。所有查询值都由 MyBatis 绑定。 */
public interface CommerceMapper {
    List<Product> products(@Param("admin") boolean admin);

    Product lockProduct(@Param("id") long id);

    int insertProduct(Product product);

    int editProduct(Product product);

    Trade lock(@Param("no") String no, @Param("owner") Integer owner);

    // 调用方已持有账号行锁，重试只需读取已提交快照，避免与订单发货的锁序相反。
    Trade byKey(@Param("owner") int owner, @Param("key") String key);

    List<Trade> trades(@Param("owner") Integer owner, @Param("cid") Integer cid, @Param("status") String status,
                       @Param("no") String no, @Param("size") int size, @Param("offset") long offset);

    long count(@Param("owner") Integer owner, @Param("cid") Integer cid, @Param("status") String status,
               @Param("no") String no);

    int insertTrade(Trade trade);

    int move(@Param("trade") Trade trade, @Param("next") String next, @Param("reason") String reason);

    int receipt(@Param("no") String no, @Param("json") String json, @Param("packages") String packages,
                @Param("balance") int balance, @Param("until") Long until);

    int audit(@Param("target") String target, @Param("action") String action, @Param("actor") String actor,
              @Param("detail") String detail);

    List<Audit> history(@Param("target") String target);

    List<Summary> reconciliation();

    Integer administrator(@Param("name") String name);
}
