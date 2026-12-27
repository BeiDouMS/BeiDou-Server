package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface GameHelperDataMapper {
    List<StoreRow> equippedItems(@Param("ids") List<Integer> ids);
    List<StoreRow> marketItems(@Param("itemId") int itemId);
}
