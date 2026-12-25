package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.ItemInformationProviderDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class ItemInformationProviderDataService extends MapperService<ItemInformationProviderDataMapper> {
    @Autowired
    public ItemInformationProviderDataService(ItemInformationProviderDataMapper mapper) {
        super(ItemInformationProviderDataMapper.class, mapper);
    }

    private ItemInformationProviderDataService(Connection connection, boolean owned) {
        super(ItemInformationProviderDataMapper.class, connection, owned);
    }

    public static ItemInformationProviderDataService open() throws SQLException {
        return new ItemInformationProviderDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> loadCardIdDataSelectMonstercarddata() throws SQLException {
        return mapped(m -> m.loadCardIdDataSelectMonstercarddata());
    }

    public List<StoreRow> getMakerReagentStatUpgradeSelectMakerreagentdata(int itemid) throws SQLException {
        return mapped(m -> m.getMakerReagentStatUpgradeSelectMakerreagentdata(itemid));
    }

    public List<StoreRow> getMakerCrystalFromLeftoverSelectDropData(int itemid) throws SQLException {
        return mapped(m -> m.getMakerCrystalFromLeftoverSelectDropData(itemid));
    }

    public List<StoreRow> getMakerItemEntrySelectMakercreatedata(int itemid) throws SQLException {
        return mapped(m -> m.getMakerItemEntrySelectMakercreatedata(itemid));
    }

    public List<StoreRow> getMakerItemEntrySelectMakerrecipedata(int itemid) throws SQLException {
        return mapped(m -> m.getMakerItemEntrySelectMakerrecipedata(itemid));
    }

    public List<StoreRow> getMakerDisassembledItemsSelectMakerrecipedata(int itemid) throws SQLException {
        return mapped(m -> m.getMakerDisassembledItemsSelectMakerrecipedata(itemid));
    }

    public List<StoreRow> getMakerDisassembledFeeSelectMakercreatedata(int itemid) throws SQLException {
        return mapped(m -> m.getMakerDisassembledFeeSelectMakercreatedata(itemid));
    }

    public List<StoreRow> getWhoDropsSelectDropData(int itemid) throws SQLException {
        return mapped(m -> m.getWhoDropsSelectDropData(itemid));
    }
}
