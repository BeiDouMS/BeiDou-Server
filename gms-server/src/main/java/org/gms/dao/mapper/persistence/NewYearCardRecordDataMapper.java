package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.GeneratedId;
import org.gms.dao.model.StoreRow;

@Mapper
public interface NewYearCardRecordDataMapper {
    int saveNewYearCardInsertNewyear(@Param("value1") int value1, @Param("value2") String value2, @Param("value3") int value3, @Param("value4") String value4, @Param("value5") String value5, @Param("value6") boolean value6, @Param("value7") boolean value7, @Param("value8") boolean value8, @Param("value9") long value9, @Param("value10") long value10, @Param("generated") GeneratedId generated);
    int updateNewYearCard(@Param("timereceived") long timereceived, @Param("id") int id);
    List<StoreRow> loadNewYearCardSelectNewyear(@Param("id") int id);
    int deleteNewYearCard(@Param("id") int id);
}
