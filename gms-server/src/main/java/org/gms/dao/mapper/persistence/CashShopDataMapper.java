package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface CashShopDataMapper {
    int giftInsertGifts(@Param("value1") int value1, @Param("value2") String value2, @Param("value3") String value3, @Param("value4") int value4, @Param("value5") int value5);
    List<StoreRow> loadGiftsSelectGifts(@Param("to") int to);
    int loadGiftsDeleteGifts(@Param("to") int to);
    int saveUpdateAccounts(@Param("nxCredit") int nxCredit, @Param("maplePoint") int maplePoint, @Param("nxPrepaid") int nxPrepaid, @Param("id") int id);
    int saveDeleteWishlists(@Param("charid") int charid);
    int saveInsertWishlists(@Param("value1") int value1, @Param("value2") int value2);
}
