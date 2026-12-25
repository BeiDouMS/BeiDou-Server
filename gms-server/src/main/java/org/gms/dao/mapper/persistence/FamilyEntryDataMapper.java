package org.gms.dao.mapper.persistence;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface FamilyEntryDataMapper {
    int updateFamilyEntryDBUpdateFamilyCharacter(@Param("familyid") int familyid, @Param("cid") int cid);
    int updateDBChangeFamilyUpdateFamilyCharacter(@Param("familyid") int familyid, @Param("seniorid") int seniorid, @Param("cid") int cid);
    int updateCharacterFamilyDBUpdateCharacters(@Param("familyid") int familyid, @Param("id") int id);
    int useEntitlementInsertFamilyEntitlement(@Param("entitlementid") int entitlementid, @Param("charid") int charid, @Param("timestamp") long timestamp);
    int refundEntitlementDeleteFamilyEntitlement(@Param("entitlementid") int entitlementid, @Param("charid") int charid);
    int saveReputationUpdateFamilyCharacter(@Param("reputation") int reputation, @Param("todaysrep") int todaysrep, @Param("totalreputation") int totalreputation, @Param("reptosenior") int reptosenior, @Param("cid") int cid);
}
