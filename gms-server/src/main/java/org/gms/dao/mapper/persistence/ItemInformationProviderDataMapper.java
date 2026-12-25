package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface ItemInformationProviderDataMapper {
    List<StoreRow> loadCardIdDataSelectMonstercarddata();
    List<StoreRow> getMakerReagentStatUpgradeSelectMakerreagentdata(@Param("itemid") int itemid);
    List<StoreRow> getMakerCrystalFromLeftoverSelectDropData(@Param("itemid") int itemid);
    List<StoreRow> getMakerItemEntrySelectMakercreatedata(@Param("itemid") int itemid);
    List<StoreRow> getMakerItemEntrySelectMakerrecipedata(@Param("itemid") int itemid);
    List<StoreRow> getMakerDisassembledItemsSelectMakerrecipedata(@Param("itemid") int itemid);
    List<StoreRow> getMakerDisassembledFeeSelectMakercreatedata(@Param("itemid") int itemid);
    List<StoreRow> getWhoDropsSelectDropData(@Param("itemid") int itemid);
}
