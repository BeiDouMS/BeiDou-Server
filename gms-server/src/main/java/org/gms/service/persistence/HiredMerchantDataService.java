package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.HiredMerchantDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class HiredMerchantDataService extends MapperService<HiredMerchantDataMapper> {
    @Autowired
    public HiredMerchantDataService(HiredMerchantDataMapper mapper) {
        super(HiredMerchantDataMapper.class, mapper);
    }

    private HiredMerchantDataService(Connection connection, boolean owned) {
        super(HiredMerchantDataMapper.class, connection, owned);
    }

    public static HiredMerchantDataService open() throws SQLException {
        return new HiredMerchantDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> buySelectCharacters(int id) throws SQLException {
        return mapped(m -> m.buySelectCharacters(id));
    }

    public int buyUpdateCharacters(long merchantMesos, int id) throws SQLException {
        return mapped(m -> m.buyUpdateCharacters(merchantMesos, id));
    }

    public int forceCloseUpdateCharacters(int id) throws SQLException {
        return mapped(m -> m.forceCloseUpdateCharacters(id));
    }
}
