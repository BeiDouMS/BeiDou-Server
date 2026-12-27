package org.gms.controller;

import com.mybatisflex.core.query.QueryWrapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.gms.constants.api.ApiConstant;
import org.gms.dao.entity.ClientPatchReleaseDO;
import org.gms.dao.entity.LauncherBannerDO;
import org.gms.dao.entity.LauncherConfigDO;
import org.gms.dao.entity.LauncherServerNodeDO;
import org.gms.dao.mapper.LauncherBannerMapper;
import org.gms.dao.mapper.LauncherConfigMapper;
import org.gms.dao.mapper.LauncherServerNodeMapper;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.SubmitBody;
import org.gms.model.dto.launcher.BasePackageScanRtnDTO;
import org.gms.model.dto.launcher.PatchPublishReqDTO;
import org.gms.model.dto.launcher.PatchStagingPreviewRtnDTO;
import org.gms.service.LauncherBootstrapService;
import org.gms.service.PatchReleaseService;
import org.gms.util.I18nUtil;
import org.gms.util.RequireUtil;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * 启动器与热更新补丁管理后台接口（ROLE_ADMIN 鉴权，供 gms-ui-next 调用）。
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/launcher")
public class LauncherAdminController {
    private final LauncherBootstrapService bootstrapService;
    private final PatchReleaseService patchReleaseService;
    private final LauncherConfigMapper configMapper;
    private final LauncherBannerMapper bannerMapper;
    private final LauncherServerNodeMapper nodeMapper;

    @Tag(name = "/launcher/" + ApiConstant.LATEST)
    @Operation(summary = "查询指定频道启动器配置")
    @GetMapping("/" + ApiConstant.LATEST + "/config")
    public ResultBody<LauncherConfigDO> getConfig(@RequestParam(defaultValue = "stable") String channel) {
        return ResultBody.success(patchReleaseService.ensureConfigRow(channel));
    }

    @Tag(name = "/launcher/" + ApiConstant.LATEST)
    @Operation(summary = "保存指定频道启动器配置")
    @PutMapping("/" + ApiConstant.LATEST + "/config")
    public ResultBody<LauncherConfigDO> saveConfig(@RequestBody SubmitBody<LauncherConfigDO> req) {
        LauncherConfigDO body = req == null ? null : req.getData();
        RequireUtil.requireNotNull(body, I18nUtil.getExceptionMessage("PARAMETER_SHOULD_NOT_NULL", "data"));
        String ch = (body.getChannel() == null || body.getChannel().isBlank()) ? "stable" : body.getChannel().trim();
        body.setChannel(ch);
        LauncherConfigDO existing = configMapper.selectOneByQuery(QueryWrapper.create().where("channel = ?", ch));
        if (existing == null) {
            body.setId(null);
            configMapper.insert(body);
        } else {
            body.setId(existing.getId());
            configMapper.update(body);
        }
        return ResultBody.success(req, body);
    }

    @Tag(name = "/launcher/" + ApiConstant.LATEST)
    @Operation(summary = "海报/主视觉列表")
    @GetMapping("/" + ApiConstant.LATEST + "/banners")
    public ResultBody<List<LauncherBannerDO>> listBanners() {
        return ResultBody.success(bannerMapper.selectListByQuery(
                QueryWrapper.create().orderBy("sort_order", false).orderBy("id", false)));
    }

    @Tag(name = "/launcher/" + ApiConstant.LATEST)
    @Operation(summary = "新增或更新海报")
    @PostMapping("/" + ApiConstant.LATEST + "/banners/save")
    public ResultBody<LauncherBannerDO> saveBanner(@RequestBody SubmitBody<LauncherBannerDO> req) {
        LauncherBannerDO body = req == null ? null : req.getData();
        RequireUtil.requireNotNull(body, I18nUtil.getExceptionMessage("PARAMETER_SHOULD_NOT_NULL", "data"));
        if (body.getId() == null) {
            bannerMapper.insert(body);
        } else {
            bannerMapper.update(body);
        }
        return ResultBody.success(req, body);
    }

    @Tag(name = "/launcher/" + ApiConstant.LATEST)
    @Operation(summary = "删除海报")
    @DeleteMapping("/" + ApiConstant.LATEST + "/banners/{id}")
    public ResultBody<Object> deleteBanner(@PathVariable("id") Long id) {
        bannerMapper.deleteById(id);
        return ResultBody.success(null);
    }

    @Tag(name = "/launcher/" + ApiConstant.LATEST)
    @Operation(summary = "上传海报图片至 client-patch/banners/")
    @PostMapping("/" + ApiConstant.LATEST + "/banners/upload")
    public ResultBody<Map<String, String>> uploadBanner(@RequestParam("file") MultipartFile file) throws IOException {
        String relPath = patchReleaseService.uploadBannerImage(file);
        return ResultBody.success(Map.of("path", relPath));
    }

    @Tag(name = "/launcher/" + ApiConstant.LATEST)
    @Operation(summary = "多区服线路列表")
    @GetMapping("/" + ApiConstant.LATEST + "/nodes")
    public ResultBody<List<LauncherServerNodeDO>> listNodes() {
        return ResultBody.success(nodeMapper.selectListByQuery(
                QueryWrapper.create().orderBy("sort_order", false).orderBy("id", true)));
    }

    @Tag(name = "/launcher/" + ApiConstant.LATEST)
    @Operation(summary = "新增或更新线路节点")
    @PostMapping("/" + ApiConstant.LATEST + "/nodes/save")
    public ResultBody<LauncherServerNodeDO> saveNode(@RequestBody SubmitBody<LauncherServerNodeDO> req) {
        LauncherServerNodeDO body = req == null ? null : req.getData();
        RequireUtil.requireNotNull(body, I18nUtil.getExceptionMessage("PARAMETER_SHOULD_NOT_NULL", "data"));
        if (body.getId() == null) {
            nodeMapper.insert(body);
        } else {
            nodeMapper.update(body);
        }
        return ResultBody.success(req, body);
    }

    @Tag(name = "/launcher/" + ApiConstant.LATEST)
    @Operation(summary = "删除线路节点")
    @DeleteMapping("/" + ApiConstant.LATEST + "/nodes/{id}")
    public ResultBody<Object> deleteNode(@PathVariable("id") Long id) {
        nodeMapper.deleteById(id);
        return ResultBody.success(null);
    }

    @Tag(name = "/launcher/" + ApiConstant.LATEST)
    @Operation(summary = "历史补丁发布版本列表")
    @GetMapping("/" + ApiConstant.LATEST + "/releases")
    public ResultBody<List<ClientPatchReleaseDO>> listReleases(@RequestParam(defaultValue = "stable") String channel) {
        return ResultBody.success(patchReleaseService.listReleases(channel));
    }

    @Tag(name = "/launcher/" + ApiConstant.LATEST)
    @Operation(summary = "扫描 staging 目录预览待发布文件与 .img 校验结果")
    @GetMapping("/" + ApiConstant.LATEST + "/releases/staging")
    public ResultBody<PatchStagingPreviewRtnDTO> previewStaging() throws IOException {
        return ResultBody.success(patchReleaseService.previewStaging());
    }

    @Tag(name = "/launcher/" + ApiConstant.LATEST)
    @Operation(summary = "扫描 staging 目录归档至对象池并发布新补丁版本")
    @PostMapping("/" + ApiConstant.LATEST + "/releases/publish")
    public ResultBody<ClientPatchReleaseDO> publish(
            @RequestBody SubmitBody<PatchPublishReqDTO> req,
            HttpServletRequest httpReq) throws IOException {
        PatchPublishReqDTO body = req == null ? null : req.getData();
        RequireUtil.requireNotNull(body, I18nUtil.getExceptionMessage("PARAMETER_SHOULD_NOT_NULL", "data"));
        ClientPatchReleaseDO rel = patchReleaseService.publish(body, resolveOrigin(httpReq));
        return ResultBody.success(req, rel);
    }

    @Tag(name = "/launcher/" + ApiConstant.LATEST)
    @Operation(summary = "一键回滚至指定历史补丁版本")
    @PostMapping("/" + ApiConstant.LATEST + "/releases/rollback/{id}")
    public ResultBody<LauncherConfigDO> rollback(@PathVariable("id") Long id) {
        return ResultBody.success(patchReleaseService.rollback(id));
    }

    @Tag(name = "/launcher/" + ApiConstant.LATEST)
    @Operation(summary = "扫描 base/ 目录生成首装分卷底包配置")
    @PostMapping("/" + ApiConstant.LATEST + "/base/scan")
    public ResultBody<BasePackageScanRtnDTO> scanBase(
            @RequestParam(defaultValue = "stable") String channel,
            @RequestParam(defaultValue = "true") boolean apply,
            HttpServletRequest httpReq) throws IOException {
        return ResultBody.success(patchReleaseService.scanBasePackages(channel, apply, resolveOrigin(httpReq)));
    }

    private String resolveOrigin(HttpServletRequest req) {
        String scheme = req.getHeader("X-Forwarded-Proto");
        if (scheme == null || scheme.isBlank()) {
            scheme = req.getScheme();
        }
        String host = req.getHeader("X-Forwarded-Host");
        if (host != null && !host.isBlank()) {
            return scheme + "://" + host;
        }
        int port = req.getServerPort();
        boolean isDefault = ("http".equalsIgnoreCase(scheme) && port == 80)
                || ("https".equalsIgnoreCase(scheme) && port == 443);
        return scheme + "://" + req.getServerName() + (isDefault ? "" : ":" + port);
    }
}
