package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface ServerApplicationDataMapper {
    int createSchema(@Param("schema") String schema);
    List<StoreRow> initDbSelectInformationSchema(@Param("schemaName") String schemaName);
}
