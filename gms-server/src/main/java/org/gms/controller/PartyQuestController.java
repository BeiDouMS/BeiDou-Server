package org.gms.controller;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.type.LogicalType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AllArgsConstructor;
import org.gms.constants.api.ApiConstant;
import org.gms.exception.BizException;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.SubmitBody;
import org.gms.service.PartyQuestService;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/** 组队副本(PQ)链路管理 REST（2026-12-08 重构：一条=一个完整副本链路）。 */
@RestController
@AllArgsConstructor
@RequestMapping("/partyQuest")
public class PartyQuestController {
    private final PartyQuestService service;

    // 次数为 0 表示不限，开关为 false 表示停用。缺少字段时不能使用这两个默认值。
    private record Config(String chainKey, Integer dailyLimit, Boolean enabled, String remark) {}
    private static final JsonMapper CONFIG_JSON = JsonMapper.builder()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .withCoercionConfig(LogicalType.Textual, cfg -> cfg
                    .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail))
            .build();

    @Tag(name = "/partyQuest/" + ApiConstant.LATEST)
    @Operation(summary = "副本链路列表（每条含阶段地图/Boss/奖励只读提取）")
    @GetMapping("/" + ApiConstant.LATEST + "/getChains")
    public ResultBody<List<Map<String, Object>>> getChains() { return ResultBody.success(service.getChains()); }

    @Tag(name = "/partyQuest/" + ApiConstant.LATEST)
    @Operation(summary = "设置副本链路每日次数/开关")
    @PostMapping(value = "/" + ApiConstant.LATEST + "/setConfig", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResultBody<Boolean> setConfig(@RequestBody byte[] body) {
        if (body == null || body.length > 8192) throw BizException.illegalArgument();
        SubmitBody<Config> request;
        try {
            request = CONFIG_JSON.readValue(body, new TypeReference<>() {});
        } catch (IOException invalid) {
            throw BizException.illegalArgument();
        }
        if (request == null || request.getRequestId() == null ||
                !request.getRequestId().matches("[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}")) {
            throw BizException.illegalArgument();
        }
        Config data = request.getData();
        if (data == null || !PartyQuestService.manages(data.chainKey()) || data.dailyLimit() == null ||
                data.dailyLimit() < 0 || data.dailyLimit() > 99 || data.enabled() == null ||
                (data.remark() != null && data.remark().codePointCount(0, data.remark().length()) > 256)) {
            throw BizException.illegalArgument();
        }
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getName() == null || auth.getName().isBlank()) {
            throw BizException.illegalArgument();
        }
        // 保留旧页面省略备注的协议。业务拒绝必须返回错误码，不能让两端审计误记为成功。
        if (!service.setConfig(data.chainKey(), data.dailyLimit(), data.enabled(), auth.getName(), data.remark())) {
            throw BizException.illegalArgument();
        }
        return ResultBody.success(request, true);
    }

    @Tag(name = "/partyQuest/" + ApiConstant.LATEST)
    @Operation(summary = "副本链路进入/完成审计查询（ID精确+名称模糊）")
    @PostMapping("/" + ApiConstant.LATEST + "/getVisits")
    public ResultBody<List<Map<String, Object>>> getVisits(@RequestBody SubmitBody<Map<String, Object>> req) {
        Map<String, Object> d = req.getData();
        return ResultBody.success(req, service.queryVisits(str(d.get("chainKey")), num(d.get("cid")), str(d.get("name")),
                str(d.get("eventType")), str(d.get("from")), str(d.get("to")), numOr(d.get("offset"), 0), numOr(d.get("limit"), 50)));
    }

    @Tag(name = "/partyQuest/" + ApiConstant.LATEST)
    @Operation(summary = "运营目标PQ名录（截图清单，标注本端实现状态）")
    @GetMapping("/" + ApiConstant.LATEST + "/getTargetList")
    public ResultBody<List<Map<String, Object>>> getTargetList() { return ResultBody.success(service.getTargetList()); }

    private static String str(Object o) { return o == null ? null : String.valueOf(o); }
    private static Integer num(Object o) {
        if (o == null) return null;
        try { return ((Number) o).intValue(); } catch (Exception e) { return null; }
    }
    private static int numOr(Object o, int def) { Integer v = num(o); return v == null ? def : v; }
}
