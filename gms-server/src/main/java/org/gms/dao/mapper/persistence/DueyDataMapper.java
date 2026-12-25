package org.gms.dao.mapper.persistence;

import java.sql.Timestamp;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.GeneratedId;
import org.gms.dao.model.StoreRow;

@Mapper
public interface DueyDataMapper {
    List<StoreRow> getAccountCharacterIdFromCNAMESelectCharacters(@Param("name") String name);
    List<StoreRow> showDueyNotificationSelectDueypackages(@Param("receiverId") int receiverId);
    int showDueyNotificationUpdateDueypackages(@Param("receiverId") int receiverId);
    int removePackageFromDBDeleteDueypackages(@Param("packageId") int packageId);
    List<StoreRow> loadPackagesSelectDueypackages(@Param("receiverId") int receiverId);
    int createPackageInsertDueypackages(@Param("receiverId") int receiverId, @Param("senderName") String senderName, @Param("mesos") long mesos, @Param("timeStamp") Timestamp timeStamp, @Param("message") String message, @Param("type") int type, @Param("generated") GeneratedId generated);
    List<StoreRow> dueyClaimPackageSelectDueypackages(@Param("packageId") int packageId);
    List<StoreRow> runDueyExpireScheduleSelectDueypackages(@Param("timeStamp") Timestamp timeStamp);
    int runDueyExpireScheduleDeleteDueypackages(@Param("timeStamp") Timestamp timeStamp);
}
