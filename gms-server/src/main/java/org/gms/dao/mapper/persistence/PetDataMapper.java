package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface PetDataMapper {
    List<StoreRow> loadFromDbSelectPets(@Param("petid") int petid);
    StoreRow lockPet(@Param("petid") int petid);
    int saveToDbUpdatePets(@Param("name") String name, @Param("level") int level, @Param("closeness") int closeness, @Param("fullness") int fullness, @Param("summoned") int summoned, @Param("flag") int flag, @Param("petid") int petid);
    int createPetInsertPets(@Param("petid") int petid, @Param("name") String name);
    int createPetInsertPets2(@Param("petid") int petid, @Param("name") String name, @Param("level") byte level, @Param("closeness") int closeness, @Param("fullness") int fullness);
}
