package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.CouponCodeDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class CouponCodeDataService extends MapperService<CouponCodeDataMapper> {
    @Autowired
    public CouponCodeDataService(CouponCodeDataMapper mapper) {
        super(CouponCodeDataMapper.class, mapper);
    }

    private CouponCodeDataService(Connection connection, boolean owned) {
        super(CouponCodeDataMapper.class, connection, owned);
    }

    public static CouponCodeDataService open() throws SQLException {
        return new CouponCodeDataService(DatabaseConnection.getConnection(), true);
    }

    public static CouponCodeDataService using(Connection connection) {
        return new CouponCodeDataService(connection, false);
    }

    public List<StoreRow> getNXCodeItemsSelectNxcodeItems(int codeid) throws SQLException {
        return mapped(m -> m.getNXCodeItemsSelectNxcodeItems(codeid));
    }

    public List<StoreRow> getNXCodeResultSelectNxcode(String code) throws SQLException {
        return mapped(m -> m.getNXCodeResultSelectNxcode(code));
    }

    public int getNXCodeResultUpdateNxcode(String retriever, int id) throws SQLException {
        return mapped(m -> m.getNXCodeResultUpdateNxcode(retriever, id));
    }
}
