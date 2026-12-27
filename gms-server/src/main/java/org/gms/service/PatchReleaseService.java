package org.gms.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONWriter;
import com.mybatisflex.core.query.QueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.gms.config.LauncherPatchProperties;
import org.gms.dao.entity.ClientPatchReleaseDO;
import org.gms.dao.entity.LauncherConfigDO;
import org.gms.dao.mapper.ClientPatchReleaseMapper;
import org.gms.dao.mapper.LauncherConfigMapper;
import org.gms.model.dto.launcher.BasePackageScanRtnDTO;
import org.gms.model.dto.launcher.PatchPublishReqDTO;
import org.gms.model.dto.launcher.PatchStagingPreviewRtnDTO;
import org.gms.util.I18nUtil;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 补丁发布与回滚引擎：staging 扫描 + .img 密钥红线检查 + 不可变 CAS objects 池归档 + Ed25519 签名 + 分卷底包扫描。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PatchReleaseService {
    private static final DateTimeFormatter CN_DATE_FMT = DateTimeFormatter.ofPattern("yyyy年M月d日");

    private final LauncherPatchProperties properties;
    private final ClientPatchReleaseMapper releaseMapper;
    private final LauncherConfigMapper configMapper;
    private final LauncherBootstrapService bootstrapService;

    /** 扫描 staging 目录并返回预览与 .img 健康校验结果。 */
    public PatchStagingPreviewRtnDTO previewStaging() throws IOException {
        properties.ensureAllDirs();
        Path stagingDir = properties.ensureSubDir("staging");
        List<PatchStagingPreviewRtnDTO.StagingFileItem> items = new ArrayList<>();
        long totalBytes = 0L;
        int warnings = 0;

        try (Stream<Path> walk = Files.walk(stagingDir)) {
            List<Path> files = walk.filter(Files::isRegularFile)
                    .sorted(Comparator.comparing(p -> stagingDir.relativize(p).toString().replace('\\', '/')))
                    .toList();
            for (Path f : files) {
                String rel = stagingDir.relativize(f).toString().replace('\\', '/');
                if (rel.endsWith(".part") || rel.startsWith(".")) {
                    continue;
                }
                long size = Files.size(f);
                String sha = sha256Hex(f);
                String fmt = extOf(rel);
                ImgCheckResult check = checkImgFile(f, fmt);
                if (!check.passed) {
                    warnings++;
                }
                totalBytes += size;
                items.add(PatchStagingPreviewRtnDTO.StagingFileItem.builder()
                        .path(rel)
                        .size(size)
                        .sha256(sha)
                        .format(fmt)
                        .imgCheckPassed(check.passed)
                        .imgCheckMessage(check.message)
                        .build());
            }
        }

        return PatchStagingPreviewRtnDTO.builder()
                .stagingDir(stagingDir.toString())
                .fileCount(items.size())
                .totalBytes(totalBytes)
                .warningCount(warnings)
                .files(items)
                .build();
    }

    /** 将 staging 目录归档至不可变 objects 池，生成 manifest.json 并入库。 */
    public ClientPatchReleaseDO publish(PatchPublishReqDTO req, String requestOrigin) throws IOException {
        if (req == null || req.getVersion() == null || req.getVersion().isBlank()) {
            throw new IllegalArgumentException(I18nUtil.getMessage("Launcher.versionRequired"));
        }
        String channel = (req.getChannel() == null || req.getChannel().isBlank()) ? "stable" : req.getChannel().trim();
        String version = sanitizeFilename(req.getVersion().trim());
        properties.ensureAllDirs();

        PatchStagingPreviewRtnDTO preview = previewStaging();
        boolean hasDeletes = req.getDeleteFiles() != null && !req.getDeleteFiles().isEmpty();
        if (preview.getFileCount() == 0 && !hasDeletes) {
            throw new IllegalStateException(I18nUtil.getMessage("Launcher.stagingEmpty"));
        }
        boolean ignoreWarn = Boolean.TRUE.equals(req.getIgnoreImgWarnings());
        if (properties.isVerifyImgMagic() && preview.getWarningCount() > 0 && !ignoreWarn) {
            throw new IllegalStateException(I18nUtil.getMessage("Launcher.imgCheckBlocked", preview.getWarningCount()));
        }

        Path stagingDir = properties.ensureSubDir("staging");
        Path objectsDir = properties.ensureSubDir("objects");
        Path manifestsDir = properties.ensureSubDir("manifests");
        LauncherConfigDO cfg = ensureConfigRow(channel);
        String patchBase = bootstrapService.resolvePatchBaseUrl(cfg, requestOrigin);

        List<Map<String, Object>> manifestFiles = new ArrayList<>();
        for (PatchStagingPreviewRtnDTO.StagingFileItem item : preview.getFiles()) {
            Path src = stagingDir.resolve(item.getPath()).normalize();
            String subPrefix = item.getSha256().substring(0, 2);
            Path objBucket = objectsDir.resolve(subPrefix);
            Files.createDirectories(objBucket);
            Path objFile = objBucket.resolve(item.getSha256());
            if (!Files.exists(objFile) || Files.size(objFile) != item.getSize()) {
                Path tmp = objBucket.resolve(item.getSha256() + ".tmp");
                Files.copy(src, tmp, StandardCopyOption.REPLACE_EXISTING);
                Files.move(tmp, objFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }

            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("path", item.getPath());
            entry.put("size", item.getSize());
            entry.put("sha256", item.getSha256());
            entry.put("format", item.getFormat());
            entry.put("url", "objects/" + subPrefix + "/" + item.getSha256());
            entry.put("required", isCoreProtectedPath(item.getPath()));
            manifestFiles.add(entry);
        }

        String releaseDate = (req.getReleaseDateText() == null || req.getReleaseDateText().isBlank())
                ? LocalDate.now().format(CN_DATE_FMT)
                : req.getReleaseDateText().trim();
        String minVer = (req.getMinClientVersion() == null || req.getMinClientVersion().isBlank())
                ? cfg.getMinClientVersion()
                : req.getMinClientVersion().trim();

        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("version", version);
        manifest.put("channel", channel);
        manifest.put("releaseDate", releaseDate);
        manifest.put("clientMinVersion", minVer);
        manifest.put("baseUrl", patchBase.endsWith("/") ? patchBase : patchBase + "/");
        manifest.put("files", manifestFiles);
        manifest.put("deleteFiles", req.getDeleteFiles() == null ? List.of() : req.getDeleteFiles());
        if (cfg.getBasePackageJson() != null && !cfg.getBasePackageJson().isBlank()) {
            manifest.put("basePackage", JSON.parse(cfg.getBasePackageJson()));
        }
        if (cfg.getLauncherSelfJson() != null && !cfg.getLauncherSelfJson().isBlank()) {
            manifest.put("launcherSelf", JSON.parse(cfg.getLauncherSelfJson()));
        }

        String manifestJson = JSON.toJSONString(manifest, JSONWriter.Feature.PrettyFormat);
        String manifestName = channel + "-" + version + ".json";
        Path manifestPath = manifestsDir.resolve(manifestName);
        Path manifestTmp = manifestsDir.resolve(manifestName + ".tmp");
        Files.writeString(manifestTmp, manifestJson, StandardCharsets.UTF_8);
        Files.move(manifestTmp, manifestPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);

        String manifestSha = sha256Hex(manifestPath);
        String manifestSig = signEd25519IfConfigured(manifestJson.getBytes(StandardCharsets.UTF_8));
        if (!manifestSig.isEmpty()) {
            Files.writeString(manifestsDir.resolve(manifestName + ".sig"), manifestSig, StandardCharsets.UTF_8);
        }

        ClientPatchReleaseDO existing = releaseMapper.selectOneByQuery(
                QueryWrapper.create().where("channel = ? AND version = ?", channel, version));
        ClientPatchReleaseDO record = ClientPatchReleaseDO.builder()
                .id(existing == null ? null : existing.getId())
                .channel(channel)
                .version(version)
                .manifestRelPath("manifests/" + manifestName)
                .manifestSha256(manifestSha)
                .manifestSig(manifestSig)
                .minClientVersion(minVer)
                .fileCount(preview.getFileCount())
                .totalBytes(preview.getTotalBytes())
                .deleteFilesJson(JSON.toJSONString(req.getDeleteFiles() == null ? List.of() : req.getDeleteFiles()))
                .releaseNotes(req.getReleaseNotes() == null ? "" : req.getReleaseNotes())
                .status("PUBLISHED")
                .createTime(new Date())
                .build();
        if (existing == null) {
            releaseMapper.insert(record);
        } else {
            releaseMapper.update(record);
        }

        if (req.getActivateNow() == null || Boolean.TRUE.equals(req.getActivateNow())) {
            cfg.setActiveReleaseId(record.getId());
            cfg.setVersionName(version);
            if (req.getVersionTitle() != null && !req.getVersionTitle().isBlank()) {
                cfg.setVersionTitle(req.getVersionTitle().trim());
            }
            cfg.setReleaseDateText(releaseDate);
            cfg.setPackageSizeText(formatHumanBytes(preview.getTotalBytes()));
            cfg.setMinClientVersion(minVer);
            configMapper.update(cfg);
        }

        log.info(I18nUtil.getLogMessage("Launcher.patchPublished"), channel, version, preview.getFileCount(), preview.getTotalBytes());
        return record;
    }

    /** 秒级回滚到指定历史发布版本（对象池文件不可变，只需切换激活指针）。 */
    public LauncherConfigDO rollback(Long releaseId) {
        ClientPatchReleaseDO target = releaseMapper.selectOneById(releaseId);
        if (target == null) {
            throw new IllegalArgumentException(I18nUtil.getMessage("Launcher.releaseNotFound", releaseId));
        }
        LauncherConfigDO cfg = ensureConfigRow(target.getChannel());
        cfg.setActiveReleaseId(target.getId());
        cfg.setVersionName(target.getVersion());
        cfg.setPackageSizeText(formatHumanBytes(target.getTotalBytes() == null ? 0L : target.getTotalBytes()));
        cfg.setMinClientVersion(target.getMinClientVersion());
        configMapper.update(cfg);
        log.info(I18nUtil.getLogMessage("Launcher.patchRolledBack"), target.getChannel(), target.getVersion(), target.getId());
        return cfg;
    }

    /** 扫描 client-patch/base/ 生成分卷 .zip 底包配置 JSON。 */
    public BasePackageScanRtnDTO scanBasePackages(String channel, boolean applyToConfig, String requestOrigin) throws IOException {
        properties.ensureAllDirs();
        Path baseDir = properties.ensureSubDir("base");
        LauncherConfigDO cfg = ensureConfigRow(channel);
        String patchBase = bootstrapService.resolvePatchBaseUrl(cfg, requestOrigin);

        List<BasePackageScanRtnDTO.BasePartItem> parts = new ArrayList<>();
        long totalCompressed = 0L;
        long estExtract = 0L;

        try (Stream<Path> ls = Files.list(baseDir)) {
            List<Path> files = ls.filter(Files::isRegularFile)
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
            for (Path f : files) {
                String name = f.getFileName().toString();
                String lower = name.toLowerCase(Locale.ROOT);
                if (!lower.endsWith(".zip") && !lower.matches(".*\\.zip\\.\\d+$") && !lower.matches(".*\\.part\\d+\\.zip$")) {
                    continue;
                }
                long sz = Files.size(f);
                String sha = sha256Hex(f);
                totalCompressed += sz;
                if (lower.endsWith(".zip")) {
                    estExtract += estimateZipUncompressedSize(f, sz);
                } else {
                    estExtract += (long) (sz * 1.45);
                }
                parts.add(BasePackageScanRtnDTO.BasePartItem.builder()
                        .name(name)
                        .url(patchBase + "/base/" + name)
                        .size(sz)
                        .sha256(sha)
                        .build());
            }
        }

        String baseVer = cfg.getVersionName() == null ? "V083.1" : cfg.getVersionName();
        Map<String, Object> baseObj = new LinkedHashMap<>();
        baseObj.put("version", baseVer);
        baseObj.put("totalCompressedBytes", totalCompressed);
        baseObj.put("extractSizeBytes", estExtract);
        baseObj.put("parts", parts);
        baseObj.put("mirrors", List.of());
        String json = JSON.toJSONString(baseObj, JSONWriter.Feature.PrettyFormat);

        if (applyToConfig) {
            cfg.setBasePackageJson(json);
            if (totalCompressed > 0) {
                cfg.setPackageSizeText(formatHumanBytes(totalCompressed));
            }
            configMapper.update(cfg);
        }

        return BasePackageScanRtnDTO.builder()
                .baseDir(baseDir.toString())
                .version(baseVer)
                .totalCompressedBytes(totalCompressed)
                .estimatedExtractBytes(estExtract)
                .basePackageJson(json)
                .parts(parts)
                .build();
    }

    /** 上传海报图片至 client-patch/banners/ 并返回可访问路径。 */
    public String uploadBannerImage(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException(I18nUtil.getMessage("Launcher.fileRequired"));
        }
        String orig = file.getOriginalFilename() == null ? "banner.png" : file.getOriginalFilename();
        String ext = extOf(orig);
        if (!List.of("png", "jpg", "jpeg", "webp").contains(ext)) {
            throw new IllegalArgumentException(I18nUtil.getMessage("Launcher.invalidImageExt"));
        }
        Path bannersDir = properties.ensureSubDir("banners");
        String targetName = "banner_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12) + "." + ext;
        Path dest = bannersDir.resolve(targetName);
        file.transferTo(dest);
        return "banners/" + targetName;
    }

    public List<ClientPatchReleaseDO> listReleases(String channel) {
        String ch = (channel == null || channel.isBlank()) ? "stable" : channel.trim();
        return releaseMapper.selectListByQuery(
                QueryWrapper.create().where("channel = ?", ch).orderBy("id", false));
    }

    public LauncherConfigDO ensureConfigRow(String channel) {
        String ch = (channel == null || channel.isBlank()) ? "stable" : channel.trim();
        LauncherConfigDO existing = configMapper.selectOneByQuery(QueryWrapper.create().where("channel = ?", ch));
        if (existing != null) {
            return existing;
        }
        LauncherConfigDO fresh = bootstrapService.getOrDefaultConfig(ch);
        fresh.setId(null);
        configMapper.insert(fresh);
        return fresh;
    }

    private long estimateZipUncompressedSize(Path zipPath, long fallbackCompressed) {
        try (ZipFile zf = new ZipFile(zipPath.toFile())) {
            long sum = 0L;
            var entries = zf.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                if (!e.isDirectory() && e.getSize() > 0) {
                    sum += e.getSize();
                }
            }
            return sum > 0 ? sum : (long) (fallbackCompressed * 1.4);
        } catch (Exception e) {
            return (long) (fallbackCompressed * 1.4);
        }
    }

    /**
     * .img 密钥与文件完整性红线门禁：
     * 标准 MapleStory .img 以 0x73 ("Property" 字符串块) 开头；校验非空且具备合法头部，
     * 同时提醒排查跨端 192 零 IV 坏包。
     */
    private ImgCheckResult checkImgFile(Path file, String format) {
        if (!"img".equalsIgnoreCase(format)) {
            return new ImgCheckResult(true, "OK");
        }
        try {
            long sz = Files.size(file);
            if (sz < 16) {
                return new ImgCheckResult(false, "IMG 文件过小 (<16B)，可能已损坏");
            }
            byte[] head = new byte[16];
            try (InputStream in = Files.newInputStream(file)) {
                int read = in.read(head);
                if (read < 4) {
                    return new ImgCheckResult(false, "无法读取 IMG 文件头");
                }
            }
            int b0 = head[0] & 0xFF;
            if (b0 != 0x73 && b0 != 0x1B) {
                return new ImgCheckResult(false, String.format("非标准 IMG 首字节 0x%02X（预期 0x73/0x1B），请核对是否经 orange-wz 正确换钥", b0));
            }
            // 检查是否为全零或疑似未转换的明文/坏包特征
            boolean allZeroRest = true;
            for (int i = 1; i < 12; i++) {
                if (head[i] != 0) {
                    allZeroRest = false;
                    break;
                }
            }
            if (allZeroRest) {
                return new ImgCheckResult(false, "IMG 头部异常全零，禁止直接推送");
            }
            return new ImgCheckResult(true, "IMG 头部校验通过");
        } catch (IOException e) {
            return new ImgCheckResult(false, "读取失败: " + e.getMessage());
        }
    }

    private boolean isCoreProtectedPath(String relPath) {
        String low = relPath.toLowerCase(Locale.ROOT);
        return low.equals("maplestory.exe")
                || low.startsWith("data/skill/")
                || low.startsWith("data/mob/")
                || low.startsWith("data/map/");
    }

    private String signEd25519IfConfigured(byte[] payload) {
        String keyPath = properties.getEd25519PrivateKeyFile();
        if (keyPath == null || keyPath.isBlank()) {
            return "";
        }
        try {
            String pem = Files.readString(Paths.get(keyPath), StandardCharsets.UTF_8)
                    .replace("-----BEGIN PRIVATE KEY-----", "")
                    .replace("-----END PRIVATE KEY-----", "")
                    .replaceAll("\\s+", "");
            byte[] der = Base64.getDecoder().decode(pem);
            PrivateKey pk = KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(der));
            Signature sig = Signature.getInstance("Ed25519");
            sig.initSign(pk);
            sig.update(payload);
            return Base64.getEncoder().encodeToString(sig.sign());
        } catch (Exception e) {
            log.warn(I18nUtil.getLogMessage("Launcher.ed25519SignFailed"), e.getMessage());
            return "";
        }
    }

    private String sha256Hex(Path file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[65536];
            try (InputStream in = Files.newInputStream(file)) {
                int n;
                while ((n = in.read(buf)) > 0) {
                    md.update(buf, 0, n);
                }
            }
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IOException("SHA-256 computation failed", e);
        }
    }

    private String extOf(String name) {
        int idx = name.lastIndexOf('.');
        return idx >= 0 ? name.substring(idx + 1).toLowerCase(Locale.ROOT) : "";
    }

    private String sanitizeFilename(String s) {
        return s.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private String formatHumanBytes(long bytes) {
        if (bytes < 1024L) {
            return bytes + " B";
        }
        double kb = bytes / 1024.0;
        if (kb < 1024.0) {
            return String.format(Locale.ROOT, "%.1f KB", kb);
        }
        double mb = kb / 1024.0;
        if (mb < 1024.0) {
            return String.format(Locale.ROOT, "%.2f MB", mb);
        }
        return String.format(Locale.ROOT, "%.2f GB", mb / 1024.0);
    }

    private record ImgCheckResult(boolean passed, String message) {
    }
}
