package org.gms.dao.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/** 启动器按频道配置实体（launcher_config）。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table("launcher_config")
public class LauncherConfigDO implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    @Id(keyType = KeyType.Auto)
    private Long id;
    private String channel;
    private String versionTitle;
    private String versionName;
    private String packageSizeText;
    private String releaseDateText;
    private String serverStatus;
    private String maintenanceNotice;
    private String patchTips;
    private String quickLinksJson;
    private String basePackageJson;
    private String launcherSelfJson;
    private String cdnBaseUrl;
    private String minClientVersion;
    private Integer allowMultiClient;
    private Long activeReleaseId;
    private Date updateTime;
    private Date createTime;
}
