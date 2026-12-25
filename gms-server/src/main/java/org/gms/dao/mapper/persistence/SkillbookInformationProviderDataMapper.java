package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface SkillbookInformationProviderDataMapper {
    List<StoreRow> fetchSkillbooksFromReactorsSelectReactordrops(@Param("itemid") int itemid, @Param("itemid2") int itemid2);
}
