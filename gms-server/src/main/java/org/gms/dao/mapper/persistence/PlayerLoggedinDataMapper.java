package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface PlayerLoggedinDataMapper {
    List<StoreRow> showDueyNotificationSelectDueypackages(@Param("receiverId") int receiverId);
    int showDueyNotificationUpdateDueypackages(@Param("receiverId") int receiverId);
}
