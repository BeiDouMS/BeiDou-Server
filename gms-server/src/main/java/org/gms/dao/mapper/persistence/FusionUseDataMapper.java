package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface FusionUseDataMapper {
    List<StoreRow> settleSelectShopitems(@Param("value1") int value1, @Param("value2") int value2);
}
