package org.gms.service.persistence;

import org.gms.dao.mapper.UnBanMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Connection;
import java.sql.SQLException;

/** 只清除被锁定账号的永久封禁和关联限制，保留临时封禁。 */
@Service
public class UnBanService extends MapperService<UnBanMapper> {
    @Autowired
    public UnBanService(UnBanMapper mapper) {
        super(UnBanMapper.class, mapper);
    }

    private UnBanService(Connection connection) {
        super(UnBanMapper.class, connection, false);
    }

    public static UnBanService using(Connection connection) {
        return new UnBanService(connection);
    }

    @Transactional(rollbackFor = Exception.class)
    public void clearBan(String characterName) throws SQLException {
        Integer id = mapped(mapper -> mapper.lockAccount(characterName));
        if (id == null || id <= 0) throw new SQLException("Unknown character account");
        mapped(mapper -> {
            mapper.clearBan(id);
            mapper.clearIp(id);
            mapper.clearMac(id);
            return null;
        });
    }
}
