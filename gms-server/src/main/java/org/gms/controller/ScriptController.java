package org.gms.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AllArgsConstructor;
import org.gms.constants.api.ApiConstant;
import org.gms.model.dto.*;
import org.gms.scripting.lowcode.FlowModel;
import org.gms.scripting.lowcode.ScriptEmitter;
import org.gms.scripting.npc.NPCScriptManager;
import org.gms.scripting.quest.QuestScriptManager;
import org.gms.service.CommandService;
import org.gms.service.ScriptDeployService;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 低代码脚本管理 REST：预览 / 部署 / reload / 读取当前 hash。
 *
 * <p>热更策略（用户拍板）：NPC/Quest/Item 依赖 dispose → resetContext「下次对话时生效」，
 * 不主动清 GraalJS 引擎缓存；event/portal/map 复用现有 GM reload；Quest 提供可选全局清缓存兜底。</p>
 */
@RestController
@AllArgsConstructor
@RequestMapping("/script")
public class ScriptController {
    private final ScriptDeployService scriptDeployService;
    private final CommandService commandService;
    private final org.gms.service.ScriptParseService scriptParseService;
    private final org.gms.service.FileTreeService fileTreeService;

    @Tag(name = "/script/" + ApiConstant.LATEST)
    @Operation(summary = "低代码模型预览为 JS（不落盘）")
    @PostMapping("/" + ApiConstant.LATEST + "/preview")
    public ResultBody<Map<String, Object>> preview(@RequestBody SubmitBody<FlowModel> request) {
        String js = ScriptEmitter.emit(request.getData());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("generatedJs", js);
        out.put("encoding", "UTF-8 (no BOM)");
        out.put("kind", request.getData().getKind());
        return ResultBody.success(request, out);
    }

    @Tag(name = "/script/" + ApiConstant.LATEST)
    @Operation(summary = "部署脚本（模型或文本；备份+staging+校验+原子替换+git提交+可选reload）")
    @PostMapping("/" + ApiConstant.LATEST + "/deploy")
    public ResultBody<ScriptDeployService.DeployResult> deploy(@RequestBody SubmitBody<LowCodeDeployDTO> request) {
        LowCodeDeployDTO d = request.getData();
        Deploy(d); // 校验前置
        ScriptDeployService.DeployResult result;
        if ("model".equals(d.getSource())) {
            if (d.getModel() == null) throw new org.gms.exception.BizException("model 不能为空");
            result = scriptDeployService.deploy(d.getModel(), inferPath(d), d.getExpectedHash(), d.isPreviewOnly());
        } else if ("content".equals(d.getSource())) {
            result = scriptDeployService.deployRaw(inferPath(d), d.getContent(), d.getExpectedHash(), d.isPreviewOnly());
        } else {
            throw new org.gms.exception.BizException("source 必须为 model 或 content");
        }
        // NPC/Quest/Item 下次对话生效；其余按 reloadAfter 执行
        if (!d.isPreviewOnly() && d.isReloadAfter() && result.deployed) reloadByType(d.getScriptType());
        return ResultBody.success(request, result);
    }

    @Tag(name = "/script/" + ApiConstant.LATEST)
    @Operation(summary = "热重载脚本缓存（event/portal/map 即时；quest 全局兜底；npc 下次对话生效）")
    @PostMapping("/" + ApiConstant.LATEST + "/reload")
    public ResultBody<Map<String, Object>> reload(@RequestBody SubmitBody<Map<String, String>> request) {
        String type = request.getData() == null ? null : request.getData().get("scriptType");
        reloadByType(type);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("scriptType", type);
        out.put("strategy", "npc/quest/item=next-npc-talk; event/portal/map=immediate");
        return ResultBody.success(request, out);
    }

    @Tag(name = "/script/" + ApiConstant.LATEST)
    @Operation(summary = "读取脚本当前 hash（供前端回填 expectedHash 乐观锁）")
    @PostMapping("/" + ApiConstant.LATEST + "/hash")
    public ResultBody<Map<String, Object>> hash(@RequestBody SubmitBody<Map<String, String>> request) {
        String path = request.getData() == null ? null : request.getData().get("path");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("path", path);
        out.put("hash", scriptDeployService.currentHash(path));
        return ResultBody.success(request, out);
    }

    @Tag(name = "/script/" + ApiConstant.LATEST)
    @Operation(summary = "反向解析已有 .js 为 FlowModel（尽力提取字面量对话，非等价回写）")
    @PostMapping("/" + ApiConstant.LATEST + "/parse")
    public ResultBody<Map<String, Object>> parse(@RequestBody SubmitBody<Map<String, String>> request) {
        Map<String, String> d = request.getData();
        org.gms.service.ScriptParseService.ParseResult r = scriptParseService.parse(
                d.get("currentKey"), d.get("title"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("flow", r.flow);
        out.put("source", r.source);
        out.put("kind", r.kind);
        out.put("warnings", r.warnings);
        return ResultBody.success(request, out);
    }

    @Tag(name = "/script/" + ApiConstant.LATEST)
    @Operation(summary = "新建脚本文件（scripts-zh-CN 对应目录，模板初始化）")
    @PostMapping("/" + ApiConstant.LATEST + "/create")
    public ResultBody<Map<String, Object>> create(@RequestBody SubmitBody<Map<String, String>> request) {
        Map<String, String> d = request.getData();
        String fileName = d.get("fileName");
        String kind = d.getOrDefault("kind", "npc");
        String dir = kindDir(kind);
        String tpl = "/* LOWCODE: new " + kind + " script */\n" + switch (kind) {
            case "portal" -> "function enter(pi) { return false; }\n";
            case "reactor" -> "function act() {}\n";
            case "quest" -> "function start(mode, type, selection) { qm.dispose(); }\n"
                    + "function end(mode, type, selection) { qm.dispose(); }\n";
            case "event" -> "function init() {}\n";
            case "map" -> "function start(ms) {}\n";
            default -> "function start() { cm.dispose(); }\n";
        };
        try {
            scriptDeployService.createNew(dir, fileName, tpl);
        } catch (IOException e) {
            throw new org.gms.exception.BizException("创建失败: " + e.getMessage());
        }
        scriptDeployService.gitCommitAndAdd("scripts-zh-CN/" + dir + "/" + fileName, "new", "new");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("path", "scripts-zh-CN/" + dir + "/" + fileName);
        return ResultBody.success(request, out);
    }

    @Tag(name = "/script/" + ApiConstant.LATEST)
    @Operation(summary = "另存为：把当前内容写到新文件名（备份原文件语义不适用，纯新增）")
    @PostMapping("/" + ApiConstant.LATEST + "/save-as")
    public ResultBody<Map<String, Object>> saveAs(@RequestBody SubmitBody<Map<String, String>> request) {
        Map<String, String> d = request.getData();
        String newName = d.get("newName");
        String kind = d.getOrDefault("kind", "npc");
        String dir = kindDir(kind);
        String rel = "scripts-zh-CN/" + dir + "/" + newName;
        try {
            scriptDeployService.createNew(dir, newName, d.getOrDefault("content", ""));
        } catch (IOException e) {
            throw new org.gms.exception.BizException("另存失败: " + e.getMessage());
        }
        scriptDeployService.gitCommitAndAdd(rel, "save-as", "save-as");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("path", rel);
        return ResultBody.success(request, out);
    }

    @Tag(name = "/script/" + ApiConstant.LATEST)
    @Operation(summary = "删除脚本（先备份到 backups/lowcode，再从工作区移除，git 记录）")
    @PostMapping("/" + ApiConstant.LATEST + "/delete")
    public ResultBody<Map<String, Object>> delete(@RequestBody SubmitBody<Map<String, String>> request) {
        Map<String, String> d = request.getData();
        java.io.File file = fileTreeService.resolveByTreeKey(d.get("currentKey"));
        if (!file.getName().equals(d.get("title")))
            throw new org.gms.exception.BizException("文件目录发生变动，请重新选择");
        scriptDeployService.backupThenDelete(file.toPath(), d.get("expectedHash"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("deleted", d.get("title"));
        return ResultBody.success(request, out);
    }

    private String kindDir(String kind) {
        return switch (kind) {
            case "npc" -> "npc";
            case "quest" -> "quest";
            case "reactor" -> "reactor";
            case "event" -> "event";
            case "item" -> "item";
            case "portal" -> "portal";
            case "map" -> "map";
            default -> throw new org.gms.exception.BizException("未知 kind: " + kind);
        };
    }

    /** reload 分派：event/portal/map 即时；quest 全局清；npc/item 不做（下次对话自然失效）。 */
    private void reloadByType(String type) {
        if (type == null) return;
        switch (type) {
            case "event" -> commandService.reloadEventsByGMCommand();
            case "portal" -> commandService.reloadPortalsByGMCommand();
            case "map" -> commandService.reloadMapsByGMCommand();
            case "quest" -> QuestScriptManager.getInstance().reloadQuestScripts();
            case "npc" -> NPCScriptManager.getInstance().reloadScripts(); // 2026-12-05 真热重载
            case "item", "reactor" -> { /* 下次触发时自然重读 */ }
            default -> throw new org.gms.exception.BizException("未知 scriptType: " + type);
        }
    }

    private String inferPath(LowCodeDeployDTO d) {
        if (d.getPath() != null && !d.getPath().isBlank()) return d.getPath();
        String dir = switch (d.getScriptType() == null ? "" : d.getScriptType()) {
            case "npc" -> "npc";
            case "quest" -> "quest";
            case "reactor" -> "reactor";
            case "event" -> "event";
            case "portal" -> "portal";
            case "map" -> "map";
            case "item" -> "item";
            default -> throw new org.gms.exception.BizException("无法推断 path，请显式提供");
        };
        String key = d.getModel() != null ? d.getModel().getTargetKey() : "custom";
        return "scripts-zh-CN/" + dir + "/" + key + ".js";
    }

    private void Deploy(LowCodeDeployDTO d) {
        if (d == null) throw new org.gms.exception.BizException("请求数据为空");
    }
}
