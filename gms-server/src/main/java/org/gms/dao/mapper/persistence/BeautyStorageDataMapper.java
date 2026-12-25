package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface BeautyStorageDataMapper {
    List<StoreRow> loadAllSelectBeautystorage(@Param("characterid") int characterid);
    int saveInsertBeautystorage(@Param("characterid") int characterid, @Param("slot") int slot, @Param("slottype") int slottype, @Param("gender") int gender, @Param("skin") int skin, @Param("hair") int hair, @Param("face") int face, @Param("hat") int hat, @Param("top") int top, @Param("bottom") int bottom, @Param("shoes") int shoes, @Param("weapon") int weapon, @Param("cashweapon") int cashweapon);
    int deleteDeleteBeautystorage(@Param("characterid") int characterid, @Param("slot") int slot, @Param("slottype") int slottype);
    List<StoreRow> getUnlockedSlotsSelectBeautyunlock(@Param("characterid") int characterid);
    int setUnlockedSlotsInsertBeautyunlock(@Param("characterid") int characterid, @Param("slots") int slots);
}
