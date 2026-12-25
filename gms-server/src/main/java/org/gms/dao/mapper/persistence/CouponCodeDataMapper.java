package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface CouponCodeDataMapper {
    List<StoreRow> getNXCodeItemsSelectNxcodeItems(@Param("codeid") int codeid);
    List<StoreRow> getNXCodeResultSelectNxcode(@Param("code") String code);
    int getNXCodeResultUpdateNxcode(@Param("retriever") String retriever, @Param("id") int id);
}
