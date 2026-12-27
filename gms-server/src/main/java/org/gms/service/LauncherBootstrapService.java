package org.gms.service;

import com.mybatisflex.core.query.QueryWrapper;
import lombok.RequiredArgsConstructor;
import org.gms.config.LauncherPatchProperties;
import org.gms.dao.entity.ClientPatchReleaseDO;
import org.gms.dao.entity.GameNoticeDO;
import org.gms.dao.entity.LauncherBannerDO;
import org.gms.dao.entity.LauncherConfigDO;
import org.gms.dao.entity.LauncherServerNodeDO;
import org.gms.dao.mapper.ClientPatchReleaseMapper;
import org.gms.dao.mapper.LauncherBannerMapper;
import org.gms.dao.mapper.LauncherConfigMapper;
import org.gms.dao.mapper.LauncherServerNodeMapper;
import org.gms.model.dto.launcher.LauncherBootstrapRtnDTO;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 启动器公开聚合与状态轮询服务。 */
@Service
@RequiredArgsConstructor
public class LauncherBootstrapService {
    private final LauncherConfigMapper configMapper;
    private final LauncherBannerMapper bannerMapper;
    private final LauncherServerNodeMapper nodeMapper;
    private final ClientPatchReleaseMapper releaseMapper;
    private final GameNoticeService noticeService;
    private final LauncherPatchProperties patchProperties;

    public LauncherConfigDO getOrDefaultConfig(String channel) {
        String ch = (channel == null || channel.isBlank()) ? "stable" : channel.trim();
        QueryWrapper qw = QueryWrapper.create().where("channel = ?", ch);
        LauncherConfigDO cfg = configMapper.selectOneByQuery(qw);
        if (cfg != null) {
            return cfg;
        }
        return LauncherConfigDO.builder()
                .channel(ch)
                .versionTitle("金银岛怀旧篇")
                .versionName("V083.1")
                .packageSizeText("增量同步")
                .releaseDateText("")
                .serverStatus("ONLINE")
                .maintenanceNotice("")
                .patchTips("选择与版本匹配的客户端可正常更新；若更新异常请点击排障诊断执行完整性修复。")
                .quickLinksJson("[]")
                .cdnBaseUrl("")
                .minClientVersion("0.83.0")
                .allowMultiClient(1)
                .build();
    }

    public LauncherBootstrapRtnDTO bootstrap(String channel, String clientVersion, String requestOrigin) {
        LauncherConfigDO cfg = getOrDefaultConfig(channel);
        String patchBase = resolvePatchBaseUrl(cfg, requestOrigin);

        ClientPatchReleaseDO activeRelease = null;
        if (cfg.getActiveReleaseId() != null) {
            activeRelease = releaseMapper.selectOneById(cfg.getActiveReleaseId());
        }

        QueryWrapper bannerQw = QueryWrapper.create()
                .where("enabled = 1 AND (channel = ? OR channel = 'all')", cfg.getChannel())
                .orderBy("sort_order", false)
                .orderBy("id", false);
        List<LauncherBannerDO> allBanners = bannerMapper.selectListByQuery(bannerQw);
        LauncherBannerDO hero = null;
        List<LauncherBannerDO> carousels = new ArrayList<>();
        for (LauncherBannerDO b : allBanners) {
            b.setImageUrl(normalizeAssetUrl(b.getImageUrl(), patchBase));
            if ("HERO".equalsIgnoreCase(b.getSlotType())) {
                if (hero == null) {
                    hero = b;
                }
            } else {
                carousels.add(b);
            }
        }

        QueryWrapper nodeQw = QueryWrapper.create()
                .where("enabled = 1")
                .orderBy("sort_order", false)
                .orderBy("id", true);
        List<LauncherServerNodeDO> nodes = nodeMapper.selectListByQuery(nodeQw);
        List<GameNoticeDO> notices = noticeService.recent(15);

        String manifestUrl = "";
        String manifestVer = "";
        String manifestSha = "";
        String manifestSig = "";
        int fileCount = 0;
        long totalBytes = 0L;
        if (activeRelease != null) {
            manifestUrl = joinUrl(patchBase, activeRelease.getManifestRelPath());
            manifestVer = activeRelease.getVersion();
            manifestSha = activeRelease.getManifestSha256();
            manifestSig = activeRelease.getManifestSig();
            fileCount = activeRelease.getFileCount() == null ? 0 : activeRelease.getFileCount();
            totalBytes = activeRelease.getTotalBytes() == null ? 0L : activeRelease.getTotalBytes();
        }

        boolean forceUpdate = isVersionLower(clientVersion, cfg.getMinClientVersion());

        return LauncherBootstrapRtnDTO.builder()
                .channel(cfg.getChannel())
                .versionTitle(cfg.getVersionTitle())
                .versionName(cfg.getVersionName())
                .packageSizeText(cfg.getPackageSizeText())
                .releaseDateText(cfg.getReleaseDateText())
                .serverStatus(cfg.getServerStatus())
                .maintenanceNotice(cfg.getMaintenanceNotice())
                .patchTips(cfg.getPatchTips())
                .minClientVersion(cfg.getMinClientVersion())
                .forceUpdate(forceUpdate)
                .allowMultiClient(cfg.getAllowMultiClient() == null || cfg.getAllowMultiClient() != 0)
                .quickLinksJson(cfg.getQuickLinksJson())
                .basePackageJson(cfg.getBasePackageJson())
                .launcherSelfJson(cfg.getLauncherSelfJson())
                .manifestUrl(manifestUrl)
                .manifestVersion(manifestVer)
                .manifestSha256(manifestSha)
                .manifestSig(manifestSig)
                .fileCount(fileCount)
                .totalBytes(totalBytes)
                .patchBaseUrl(patchBase)
                .heroBanner(hero)
                .carouselBanners(carousels)
                .serverNodes(nodes)
                .notices(notices)
                .build();
    }

    public Map<String, Object> status(String channel) {
        LauncherConfigDO cfg = getOrDefaultConfig(channel);
        Map<String, Object> map = new HashMap<>();
        map.put("channel", cfg.getChannel());
        map.put("serverStatus", cfg.getServerStatus());
        map.put("maintenanceNotice", cfg.getMaintenanceNotice());
        map.put("versionName", cfg.getVersionName());
        map.put("activeReleaseId", cfg.getActiveReleaseId());
        return map;
    }

    public String resolvePatchBaseUrl(LauncherConfigDO cfg, String requestOrigin) {
        if (cfg.getCdnBaseUrl() != null && !cfg.getCdnBaseUrl().isBlank()) {
            return trimTrailingSlash(cfg.getCdnBaseUrl().trim());
        }
        String prefix = patchProperties.getPublicPathPrefix();
        if (prefix == null || prefix.isBlank()) {
            prefix = "/public/patch";
        }
        if (requestOrigin == null || requestOrigin.isBlank()) {
            return trimTrailingSlash(prefix);
        }
        return trimTrailingSlash(requestOrigin) + (prefix.startsWith("/") ? prefix : "/" + prefix);
    }

    private String normalizeAssetUrl(String raw, String patchBase) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return trimmed;
        }
        return joinUrl(patchBase, trimmed);
    }

    private String joinUrl(String base, String rel) {
        if (rel == null || rel.isBlank()) {
            return base;
        }
        String b = trimTrailingSlash(base);
        String r = rel.startsWith("/") ? rel.substring(1) : rel;
        return b + "/" + r;
    }

    private String trimTrailingSlash(String s) {
        String out = s;
        while (out.endsWith("/")) {
            out = out.substring(0, out.length() - 1);
        }
        return out;
    }

    /** 简单语义版本号比较（如 0.83.0 < 0.83.12）；clientVersion 为空时不强制拦截。 */
    private boolean isVersionLower(String actual, String minRequired) {
        if (actual == null || actual.isBlank() || minRequired == null || minRequired.isBlank()) {
            return false;
        }
        String[] a = actual.replaceAll("[^0-9.]", "").split("\\.");
        String[] b = minRequired.replaceAll("[^0-9.]", "").split("\\.");
        int n = Math.max(a.length, b.length);
        for (int i = 0; i < n; i++) {
            int va = i < a.length && !a[i].isEmpty() ? parseIntSafe(a[i]) : 0;
            int vb = i < b.length && !b[i].isEmpty() ? parseIntSafe(b[i]) : 0;
            if (va != vb) {
                return va < vb;
            }
        }
        return false;
    }

    private int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
