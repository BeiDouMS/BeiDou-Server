package org.gms.dao.mapper;

import com.mybatisflex.core.BaseMapper;
import org.gms.dao.entity.AccountsDO;

/**
 *  映射层。
 *
 * @author sleep
 * @since 2024-05-24
 */
public interface AccountsMapper extends BaseMapper<AccountsDO> {
    void updateAllLoggedIn(Integer value);

    AccountsDO selectOneByName(String name);

    void addAccount(AccountsDO accountsDO);
}
