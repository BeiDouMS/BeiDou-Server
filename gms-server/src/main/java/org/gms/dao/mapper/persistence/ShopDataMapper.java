package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface ShopDataMapper {
    List<StoreRow> createFromDBSelectShops(@Param("shopid") int shopid);
    List<StoreRow> createFromDBSelectShops2(@Param("npcid") int npcid);
    List<StoreRow> createFromDBSelectShopitems(@Param("shopid") int shopid);
}
