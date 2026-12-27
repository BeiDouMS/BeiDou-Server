package org.gms.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AllArgsConstructor;
import org.gms.constants.api.ApiConstant;
import org.gms.dao.entity.SkillSchemeDO;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.SubmitBody;
import org.gms.exception.BizException;
import org.gms.service.skill.SkillSchemeFields;
import org.gms.service.skill.SkillSchemeService;
import org.gms.util.I18nUtil;
import org.gms.util.RequireUtil;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 技改方案管理 API。
 * 版本语义：第一版=客户端版本（只读），只能复制出可编辑版；diff 恒对第一版。
 */
@RestController
@AllArgsConstructor
@RequestMapping("/skillScheme")
public class SkillSchemeController {
    private final SkillSchemeService skillSchemeService;

    @Tag(name = "/skillScheme/" + ApiConstant.LATEST)
    @Operation(summary = "方案列表（客户端版本置顶）")
    @GetMapping("/" + ApiConstant.LATEST + "/list")
    public ResultBody<List<SkillSchemeDO>> list() {
        return ResultBody.success(skillSchemeService.list());
    }

    @Tag(name = "/skillScheme/" + ApiConstant.LATEST)
    @Operation(summary = "字段元数据（UI 列驱动）")
    @GetMapping("/" + ApiConstant.LATEST + "/fieldMeta")
    public ResultBody<List<Map<String, Object>>> fieldMeta() {
        return ResultBody.success(skillSchemeService.fieldMeta());
    }

    @Tag(name = "/skillScheme/" + ApiConstant.LATEST)
    @Operation(summary = "技能名表（skillId → name，来自 String.wz），UI 技能树展示用")
    @GetMapping("/" + ApiConstant.LATEST + "/skillNames")
    public ResultBody<Map<Integer, String>> skillNames() {
        return ResultBody.success(skillSchemeService.skillNames());
    }

    @Tag(name = "/skillScheme/" + ApiConstant.LATEST)
    @Operation(summary = "技能树元数据（大职业/几转/描述/maxLevel）")
    @GetMapping("/" + ApiConstant.LATEST + "/skillTree")
    public ResultBody<List<Map<String, Object>>> skillTree() {
        return ResultBody.success(skillSchemeService.skillTree());
    }

    @Tag(name = "/skillScheme/" + ApiConstant.LATEST)
    @Operation(summary = "扫描客户端 Data 技能资源目录（img/wz/nx/xml 清单）")
    @GetMapping("/" + ApiConstant.LATEST + "/scanSource")
    public ResultBody<Map<String, Object>> scanSource(@RequestParam("sourceDir") String sourceDir) {
        return ResultBody.success(skillSchemeService.scanSource(sourceDir));
    }

    @Tag(name = "/skillScheme/" + ApiConstant.LATEST)
    @Operation(summary = "从客户端版本数据初始化首个只读基线")
    @PostMapping("/" + ApiConstant.LATEST + "/initBaseline")
    public ResultBody<SkillSchemeDO> initBaseline(@RequestBody SubmitBody<Map<String, Object>> request) {
        Map<String, Object> body = request.getData();
        String sourceDir = body == null ? null : (String) body.get("sourceDir");
        if (body != null && Boolean.TRUE.equals(body.get("force"))) {
            throw new org.gms.exception.BizException(org.gms.util.I18nUtil.getExceptionMessage("adminweb.invalid"));
        }
        return ResultBody.success(request, skillSchemeService.initBaseline(sourceDir, false));
    }

    @Tag(name = "/skillScheme/" + ApiConstant.LATEST)
    @Operation(summary = "从已加载的原始技能补齐唯一未发布基线，不覆盖已有字段")
    @PostMapping("/" + ApiConstant.LATEST + "/fillBaseline")
    public ResultBody<Map<String, Integer>> fillBaseline(@RequestBody SubmitBody<Map<String, Object>> request) {
        Map<String, Object> body = request.getData();
        RequireUtil.requireNotNull(body, "data");
        if (body.size() != 1) throw SkillSchemeFields.error("fillBlocked");
        long schemeId = SkillSchemeFields.requireSchemeId(body.get("schemeId"));
        return ResultBody.success(request, skillSchemeService.fillBaseline(schemeId));
    }

    @Tag(name = "/skillScheme/" + ApiConstant.LATEST)
    @Operation(summary = "复制方案为新版本（baseline 恒指向客户端版本）")
    @PostMapping("/" + ApiConstant.LATEST + "/copy")
    public ResultBody<SkillSchemeDO> copy(@RequestBody SubmitBody<Map<String, Object>> request) {
        Map<String, Object> body = request.getData();
        RequireUtil.requireNotNull(body, "data");
        long sourceId = SkillSchemeFields.requireSchemeId(body.get("sourceId"));
        String newName = (String) body.get("newName");
        return ResultBody.success(request, skillSchemeService.copy(sourceId, newName));
    }

    @Tag(name = "/skillScheme/" + ApiConstant.LATEST)
    @Operation(summary = "更新草稿单个等级的字段，可同时提供原值")
    @PostMapping("/" + ApiConstant.LATEST + "/updateEntry")
    public ResultBody<Object> updateEntry(@RequestBody SubmitBody<Map<String, Object>> request) {
        Map<String, Object> body = request.getData();
        RequireUtil.requireNotNull(body, "data");
        if (!(body.get("fields") instanceof Map<?, ?> fields)
                || body.containsKey("before") && !(body.get("before") instanceof Map<?, ?>)) {
            throw new BizException(I18nUtil.getMessage("SkillScheme.invalidBatch"));
        }
        skillSchemeService.updateEntry(SkillSchemeFields.requireSchemeId(body.get("schemeId")),
                SkillSchemeFields.requireInt(body.get("skillId")), SkillSchemeFields.requireInt(body.get("level")),
                fields, (Map<?, ?>) body.get("before"));
        return ResultBody.success(request, null);
    }

    @Tag(name = "/skillScheme/" + ApiConstant.LATEST)
    @Operation(summary = "按原值校验并批量保存技改草稿，返回实际修改字段数")
    @PostMapping("/" + ApiConstant.LATEST + "/batchUpdate")
    public ResultBody<Map<String, Integer>> batchUpdate(@RequestBody SubmitBody<Map<String, Object>> request) {
        Map<String, Object> body = request.getData();
        RequireUtil.requireNotNull(body, "data");
        int updated = skillSchemeService.batchUpdate(SkillSchemeFields.requireSchemeId(body.get("schemeId")),
                SkillSchemeFields.parseChanges(body.get("changes")));
        return ResultBody.success(request, Map.of("updated", updated));
    }

    @Tag(name = "/skillScheme/" + ApiConstant.LATEST)
    @Operation(summary = "方案完整字段表（skillId → level → 字段值），供等级编辑 UI")
    @GetMapping("/" + ApiConstant.LATEST + "/entries/{schemeId}")
    public ResultBody<Map<Integer, Map<Integer, Map<String, Object>>>> entries(
            @PathVariable("schemeId") long schemeId) {
        return ResultBody.success(skillSchemeService.entries(schemeId));
    }

    @Tag(name = "/skillScheme/" + ApiConstant.LATEST)
    @Operation(summary = "相对客户端版本 diff（skillId → level → 字段(old,new)）")
    @GetMapping("/" + ApiConstant.LATEST + "/diff/{schemeId}")
    public ResultBody<Map<Integer, Map<Integer, Map<String, Object[]>>>> diff(
            @PathVariable("schemeId") long schemeId) {
        return ResultBody.success(skillSchemeService.diff(schemeId));
    }

    @Tag(name = "/skillScheme/" + ApiConstant.LATEST)
    @Operation(summary = "激活方案（全局唯一；热载 + 广播覆盖包）")
    @PostMapping("/" + ApiConstant.LATEST + "/activate")
    public ResultBody<Map<String, Object>> activate(@RequestBody SubmitBody<Map<String, Object>> request) {
        Map<String, Object> body = request.getData();
        RequireUtil.requireNotNull(body, "data");
        long schemeId = SkillSchemeFields.requireSchemeId(body.get("schemeId"));
        int diffSkills;
        if (body.containsKey("expectedActiveId") || body.containsKey("expectedDiff")) {
            if (body.get("expectedActiveId") == null || !(body.get("expectedDiff") instanceof Map<?, ?> expectedDiff)) {
                throw new BizException(I18nUtil.getMessage("SkillScheme.invalidPreview"));
            }
            diffSkills = skillSchemeService.activate(schemeId,
                    SkillSchemeFields.requireActiveId(body.get("expectedActiveId")), expectedDiff);
        } else {
            diffSkills = skillSchemeService.activate(schemeId);
        }
        return ResultBody.success(request, Map.of("diffSkills", diffSkills));
    }
}
