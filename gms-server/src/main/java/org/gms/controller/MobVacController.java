package org.gms.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.Data;
import org.gms.constants.api.ApiConstant;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.SubmitBody;
import org.gms.server.mobvac.MobVacGlobalConfig;
import org.gms.server.mobvac.MobVacManager;
import org.gms.server.mobvac.MobVacPolicyEngine;
import org.gms.server.mobvac.MobVacSession;
import org.gms.server.mobvac.MobVacStore;
import org.gms.server.mobvac.MobVacUserRule;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 聚灵磁珠（地图吸怪）与反第三方吸怪一体化管理接口。
 * 所有配置、个人名单、实时监控、强关熔断、反外挂检测与审计日志均收口于本控制器。
 */
@RestController
@RequestMapping("/mobVac")
public class MobVacController {

    private String operator() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null || auth.getName() == null ? "system" : auth.getName();
    }

    @Data
    public static class CloseMapReq {
        private int worldId;
        private int channelId;
        private int mapId;
    }

    @Data
    public static class AuditQueryReq {
        private String eventType;
        private String keyword;
        private Integer mapId;
        private String result;
        private String from;
        private String to;
        private int page = 1;
        private int pageSize = 20;
    }

    @Data
    public static class DetectQueryReq {
        private String detectType;
        private String actionTaken;
        private String keyword;
        private Integer mapId;
        private String from;
        private String to;
        private int page = 1;
        private int pageSize = 20;
    }

    @Tag(name = "/mobVac/" + ApiConstant.LATEST)
    @Operation(summary = "吸怪管理概览（全局配置摘要+在线会话数+个人规则数+今日违规拦截数）")
    @GetMapping("/" + ApiConstant.LATEST + "/summary")
    public ResultBody<Map<String, Object>> summary() {
        MobVacGlobalConfig cfg = MobVacManager.getGlobalConfig();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("globalConfig", cfg);
        out.put("activeSessionCount", MobVacManager.listActiveSessions().size());
        out.put("userRuleCount", MobVacManager.getAllUserRules().size());
        out.put("todayDetectCount", MobVacStore.countTodayDetections());
        return ResultBody.success(out);
    }

    @Tag(name = "/mobVac/" + ApiConstant.LATEST)
    @Operation(summary = "读取全局配置与反外挂配置")
    @GetMapping("/" + ApiConstant.LATEST + "/global")
    public ResultBody<MobVacGlobalConfig> getGlobalConfig() {
        return ResultBody.success(MobVacManager.getGlobalConfig());
    }

    @Tag(name = "/mobVac/" + ApiConstant.LATEST)
    @Operation(summary = "保存全局配置与反外挂配置并立即对在线会话生效")
    @PostMapping("/" + ApiConstant.LATEST + "/global")
    public ResultBody<MobVacGlobalConfig> saveGlobalConfig(@RequestBody SubmitBody<MobVacGlobalConfig> request) {
        MobVacGlobalConfig body = request == null || request.getData() == null
                ? MobVacGlobalConfig.defaults()
                : request.getData();
        return ResultBody.success(request, MobVacManager.updateGlobalConfig(body, operator()));
    }

    @Tag(name = "/mobVac/" + ApiConstant.LATEST)
    @Operation(summary = "获取全部个人名单与差异化配置规则")
    @GetMapping("/" + ApiConstant.LATEST + "/rules")
    public ResultBody<List<MobVacUserRule>> listRules() {
        return ResultBody.success(MobVacManager.getAllUserRules());
    }

    @Tag(name = "/mobVac/" + ApiConstant.LATEST)
    @Operation(summary = "新增或更新个人白名单/黑名单配置（保存后即时重算在线会话）")
    @PostMapping("/" + ApiConstant.LATEST + "/rules/save")
    public ResultBody<MobVacUserRule> saveRule(@RequestBody SubmitBody<MobVacUserRule> request) {
        MobVacUserRule rule = request == null ? null : request.getData();
        if (rule == null || rule.getTargetId() <= 0) {
            throw new IllegalArgumentException("请选择有效的目标角色或账号");
        }
        return ResultBody.success(request, MobVacManager.saveUserRule(rule, operator()));
    }

    @Tag(name = "/mobVac/" + ApiConstant.LATEST)
    @Operation(summary = "删除指定个人规则（删除后即时重算在线会话）")
    @DeleteMapping("/" + ApiConstant.LATEST + "/rules/{id}")
    public ResultBody<Boolean> deleteRule(@PathVariable("id") long id) {
        return ResultBody.success(MobVacManager.deleteUserRule(id, operator()));
    }

    @Tag(name = "/mobVac/" + ApiConstant.LATEST)
    @Operation(summary = "检索账号或角色（供后台添加个人名单时自动联想）")
    @GetMapping("/" + ApiConstant.LATEST + "/targets/search")
    public ResultBody<List<MobVacStore.TargetLookup>> searchTargets(
            @RequestParam(name = "targetType", defaultValue = "CHARACTER") String targetType,
            @RequestParam(name = "keyword", defaultValue = "") String keyword) {
        return ResultBody.success(MobVacStore.lookupTargets(targetType, keyword, 20));
    }

    @Tag(name = "/mobVac/" + ApiConstant.LATEST)
    @Operation(summary = "获取全服实时运行中的吸怪地图列表")
    @GetMapping("/" + ApiConstant.LATEST + "/sessions")
    public ResultBody<List<Map<String, Object>>> listSessions() {
        long nowMs = System.currentTimeMillis();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (MobVacSession s : MobVacManager.listActiveSessions()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("worldId", s.getWorldId());
            m.put("channelId", s.getChannelId());
            m.put("mapId", s.getMapId());
            m.put("mapName", s.getMapName());
            m.put("ownerAccountId", s.getOwnerAccountId());
            m.put("ownerCharId", s.getOwnerCharId());
            m.put("ownerName", s.getOwnerName());
            m.put("anchorX", s.getAnchorX());
            m.put("anchorY", s.getAnchorY());
            m.put("anchorFh", s.getAnchorFh());
            m.put("gatherRadius", s.getGatherRadius());
            m.put("policySource", s.getPolicySource());
            m.put("durationMinutes", s.getDurationMinutes());
            m.put("startedAt", MobVacPolicyEngine.formatTime(MobVacPolicyEngine.fromEpochMs(s.getStartedAtMs())));
            m.put("expireAt", s.getExpireAtMs() <= 0L ? ""
                    : MobVacPolicyEngine.formatTime(MobVacPolicyEngine.fromEpochMs(s.getExpireAtMs())));
            m.put("remainingSeconds", s.remainingSeconds(nowMs));
            m.put("lastActivityAt", MobVacPolicyEngine.formatTime(MobVacPolicyEngine.fromEpochMs(s.getLastActivityAtMs())));
            rows.add(m);
        }
        return ResultBody.success(rows);
    }

    @Tag(name = "/mobVac/" + ApiConstant.LATEST)
    @Operation(summary = "强制关闭指定地图的吸怪状态")
    @PostMapping("/" + ApiConstant.LATEST + "/sessions/close")
    public ResultBody<Boolean> closeSession(@RequestBody SubmitBody<CloseMapReq> request) {
        CloseMapReq req = request == null ? null : request.getData();
        if (req == null) {
            return ResultBody.success(request, false);
        }
        return ResultBody.success(request,
                MobVacManager.forceCloseMap(req.getWorldId(), req.getChannelId(), req.getMapId(), operator()));
    }

    @Tag(name = "/mobVac/" + ApiConstant.LATEST)
    @Operation(summary = "一键全服熔断关闭所有运行中的吸怪会话")
    @PostMapping("/" + ApiConstant.LATEST + "/sessions/closeAll")
    public ResultBody<Integer> closeAllSessions(@RequestBody(required = false) SubmitBody<Object> request) {
        int closed = MobVacManager.forceCloseAll(operator());
        return request == null ? ResultBody.success(closed) : ResultBody.success(request, closed);
    }

    @Tag(name = "/mobVac/" + ApiConstant.LATEST)
    @Operation(summary = "分页查询吸怪操作审计日志")
    @PostMapping("/" + ApiConstant.LATEST + "/audit/list")
    public ResultBody<MobVacStore.PageResult<MobVacStore.AuditLogRow>> queryAudit(
            @RequestBody SubmitBody<AuditQueryReq> request) {
        AuditQueryReq q = request == null || request.getData() == null ? new AuditQueryReq() : request.getData();
        return ResultBody.success(request, MobVacStore.queryAuditLogs(
                q.getEventType(), q.getKeyword(), q.getMapId(), q.getResult(),
                parseDateTime(q.getFrom()), parseDateTime(q.getTo()), q.getPage(), q.getPageSize()));
    }

    @Tag(name = "/mobVac/" + ApiConstant.LATEST)
    @Operation(summary = "分页查询反第三方吸怪检测与封禁证据日志")
    @PostMapping("/" + ApiConstant.LATEST + "/detect/list")
    public ResultBody<MobVacStore.PageResult<MobVacStore.DetectLogRow>> queryDetect(
            @RequestBody SubmitBody<DetectQueryReq> request) {
        DetectQueryReq q = request == null || request.getData() == null ? new DetectQueryReq() : request.getData();
        return ResultBody.success(request, MobVacStore.queryDetectLogs(
                q.getDetectType(), q.getActionTaken(), q.getKeyword(), q.getMapId(),
                parseDateTime(q.getFrom()), parseDateTime(q.getTo()), q.getPage(), q.getPageSize()));
    }

    private static LocalDateTime parseDateTime(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String text = raw.trim().replace('T', ' ');
        try {
            return LocalDateTime.parse(text, MobVacPolicyEngine.TIME_FMT);
        } catch (Exception ignored) {
            return null;
        }
    }
}
