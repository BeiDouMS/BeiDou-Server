package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface EnterMTSDataMapper {
    List<StoreRow> handlePacketSelectMtsItems();
    List<StoreRow> handlePacketSelectMtsItems2();
    List<StoreRow> getNotYetSoldSelectMtsItems(@Param("seller") int seller);
    List<StoreRow> getTransferSelectMtsItems(@Param("seller") int seller);
}
