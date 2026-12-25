package org.gms.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AllArgsConstructor;
import org.gms.constants.api.ApiConstant;
import org.gms.exception.BizException;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.SubmitBody;
import org.gms.service.SideMenuService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 侧栏统一功能菜单 Web 管理 — DB 权威 JSON 快照 + revision 下发。
 * 与 WeatherController / WitchConfigController 同范式（/sideMenu/v1/**）。
 */
@RestController
@AllArgsConstructor
@RequestMapping("/sideMenu")
public class SideMenuController {
    private final SideMenuService sideMenuService;

    @Tag(name = "/sideMenu/" + ApiConstant.LATEST)
    @Operation(summary = "当前菜单快照（jsonText + revision；表空返回 revision=0）")
    @GetMapping("/{v}/get")
    public ResultBody<Object> get(@PathVariable("v") String v) {
        return ResultBody.success(sideMenuService.snapshot());
    }

    @Tag(name = "/sideMenu/" + ApiConstant.LATEST)
    @Operation(summary = "当前 revision（客户端轮询热重载用）")
    @GetMapping("/{v}/revision")
    public ResultBody<Object> revision(@PathVariable("v") String v) {
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("revision", sideMenuService.revision());
        return ResultBody.success(out);
    }

    @Tag(name = "/sideMenu/" + ApiConstant.LATEST)
    @Operation(summary = "按读取版本发布整棵菜单树，事务提交后广播")
    @PostMapping("/{v}/save")
    public ResultBody<Object> save(@PathVariable("v") String v,
                                   @RequestBody SubmitBody<Map<String, Object>> request) {
        Map<String, Object> data = request == null ? null : request.getData();
        if (data == null || !(data.get("jsonText") instanceof String json)
                || (data.get("remark") != null && !(data.get("remark") instanceof String))) {
            throw new BizException("菜单参数无效");
        }
        Object revision = data.get("expectedRevision");
        if (data.containsKey("expectedRevision") && !(revision instanceof Integer || revision instanceof Long)) {
            throw new BizException("菜单版本无效");
        }
        long next = sideMenuService.save(json, (String) data.get("remark"),
                revision == null ? null : ((Number) revision).longValue());
        return ResultBody.success(request, Map.of("revision", next));
    }

    @Tag(name = "/sideMenu/" + ApiConstant.LATEST)
    @Operation(summary = "可绑定内置功能列表（Web 下拉）")
    @GetMapping("/{v}/feature/list")
    public ResultBody<Object> features(@PathVariable("v") String v) {
        return ResultBody.success(sideMenuService.bindableFeatures());
    }

    @Tag(name = "/sideMenu/" + ApiConstant.LATEST)
    @Operation(summary = "可选图标 key 列表（Web 下拉）")
    @GetMapping("/{v}/icon/list")
    public ResultBody<Object> icons(@PathVariable("v") String v) {
        return ResultBody.success(sideMenuService.iconKeys());
    }

    @Tag(name = "/sideMenu/" + ApiConstant.LATEST)
    @Operation(summary = "可绑定 NPC 脚本列表（scripts/npc 数字文件名 → NpcScript.arg）")
    @GetMapping("/{v}/npc-script/list")
    public ResultBody<Object> npcScripts(@PathVariable("v") String v) {
        return ResultBody.success(sideMenuService.listNpcScripts());
    }
}
