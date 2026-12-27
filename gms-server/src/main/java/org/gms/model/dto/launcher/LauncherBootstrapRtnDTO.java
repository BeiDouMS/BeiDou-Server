package org.gms.model.dto.launcher;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.gms.dao.entity.GameNoticeDO;
import org.gms.dao.entity.LauncherBannerDO;
import org.gms.dao.entity.LauncherServerNodeDO;

import java.util.List;

/** 启动器公开聚合接口返回体（GET /public/launcher/v1/bootstrap）。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LauncherBootstrapRtnDTO {
    private String channel;
    private String versionTitle;
    private String versionName;
    private String packageSizeText;
    private String releaseDateText;
    private String serverStatus;
    private String maintenanceNotice;
    private String patchTips;
    private String minClientVersion;
    private boolean forceUpdate;
    private boolean allowMultiClient;
    private String quickLinksJson;
    private String basePackageJson;
    private String launcherSelfJson;
    private String manifestUrl;
    private String manifestVersion;
    private String manifestSha256;
    private String manifestSig;
    private Integer fileCount;
    private Long totalBytes;
    private String patchBaseUrl;
    private LauncherBannerDO heroBanner;
    private List<LauncherBannerDO> carouselBanners;
    private List<LauncherServerNodeDO> serverNodes;
    private List<GameNoticeDO> notices;
}
