package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.SkillbookInformationProviderDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class SkillbookInformationProviderDataService extends MapperService<SkillbookInformationProviderDataMapper> {
    @Autowired
    public SkillbookInformationProviderDataService(SkillbookInformationProviderDataMapper mapper) {
        super(SkillbookInformationProviderDataMapper.class, mapper);
    }

    private SkillbookInformationProviderDataService(Connection connection, boolean owned) {
        super(SkillbookInformationProviderDataMapper.class, connection, owned);
    }

    public static SkillbookInformationProviderDataService open() throws SQLException {
        return new SkillbookInformationProviderDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> fetchSkillbooksFromReactorsSelectReactordrops(int itemid, int itemid2) throws SQLException {
        return mapped(m -> m.fetchSkillbooksFromReactorsSelectReactordrops(itemid, itemid2));
    }
}
