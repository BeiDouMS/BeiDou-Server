package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.gms.dao.model.StoreRow;

@Mapper
public interface DamageSkinCatalogDataMapper {
    List<StoreRow> loadOrSeedSelectXyDamageskinCatalog();
}
