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
    List<StoreRow> loadPackagesSelectDueypackages(@Param("receiverId") int receiverId);
    int createPackageInsertDueypackages(@Param("receiverId") int receiverId, @Param("senderName") String senderName, @Param("mesos") long mesos, @Param("timeStamp") Timestamp timeStamp, @Param("message") String message, @Param("type") int type, @Param("generated") GeneratedId generated);
    StoreRow lockPackage(@Param("packageId") int packageId, @Param("receiverId") int receiverId);
    List<StoreRow> lockContents(@Param("packageId") int packageId);
    int removeContents(@Param("packageId") int packageId);
    int removePackage(@Param("packageId") int packageId, @Param("receiverId") int receiverId);
    List<StoreRow> expired(@Param("cutoff") Timestamp cutoff, @Param("after") int after);
}
