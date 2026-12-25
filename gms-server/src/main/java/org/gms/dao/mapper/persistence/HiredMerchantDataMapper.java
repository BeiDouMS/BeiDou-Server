package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface HiredMerchantDataMapper {
    List<StoreRow> buySelectCharacters(@Param("id") int id);
    int buyUpdateCharacters(@Param("merchantMesos") long merchantMesos, @Param("id") int id);
    int forceCloseUpdateCharacters(@Param("id") int id);
}
