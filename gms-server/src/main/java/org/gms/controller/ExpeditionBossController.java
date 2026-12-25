package org.gms.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AllArgsConstructor;
import org.gms.constants.api.ApiConstant;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.SubmitBody;
import org.gms.server.expeditions.ExpeditionBossQueryStore;
import org.gms.service.ExpeditionBossService;
import org.gms.util.I18nUtil;
import org.gms.util.RequireUtil;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 远征 Boss 完整信息管理 REST（2026-12-08）。路径风格 /{controller}/{version}/{action}。 */
@RestController
@AllArgsConstructor
@RequestMapping("/expeditionBoss")
public class ExpeditionBossController {
    private final ExpeditionBossService service;

    private String operator() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null ? "system" : auth.getName();
    }

    @Tag(name = "/expeditionBoss/" + ApiConstant.LATEST)
    @Operation(summary = "远征类型配置（人数/等级/注册时长/每日次数）")
    @GetMapping("/" + ApiConstant.LATEST + "/getTypes")
    public ResultBody<List<Map<String, Object>>> getTypes() {
        return ResultBody.success(service.getTypes());
    }

    @Tag(name = "/expeditionBoss/" + ApiConstant.LATEST)
    @Operation(summary = "本端未实现的远征boss标注清单")
    @GetMapping("/" + ApiConstant.LATEST + "/getMissingBosses")
    public ResultBody<List<Map<String, Object>>> getMissingBosses() {
        return ResultBody.success(service.getMissingBosses());
    }

    @Tag(name = "/expeditionBoss/" + ApiConstant.LATEST)
    @Operation(summary = "设置远征每日次数（0=不限，热更）")
    @PostMapping("/" + ApiConstant.LATEST + "/setDailyLimit")
    public ResultBody<Boolean> setDailyLimit(@RequestBody SubmitBody<Map<String, Object>> request) {
        Map<String, Object> d = request.getData();
        String error = I18nUtil.getExceptionMessage("ILLEGAL_PARAMETERS");
        RequireUtil.requireTrue(d != null && d.get("type") instanceof String && d.get("limit") instanceof Number, error);
        Number limit = (Number) d.get("limit");
        RequireUtil.requireTrue(limit.doubleValue() == limit.intValue()
                && service.setDailyLimit((String) d.get("type"), limit.intValue(), operator()), error);
        return ResultBody.success(request, true);
    }

    @Tag(name = "/expeditionBoss/" + ApiConstant.LATEST)
    @Operation(summary = "玩家已用次数（ID精确+名称模糊）")
    @PostMapping("/" + ApiConstant.LATEST + "/getUsage")
    public ResultBody<List<ExpeditionBossQueryStore.UsageRow>> getUsage(@RequestBody SubmitBody<Map<String, Object>> request) {
        Map<String, Object> d = request.getData();
        return ResultBody.success(request, service.queryUsage(
                num(d.get("worldId")), str(d.get("bossType")), num(d.get("cid")), str(d.get("name")),
                (Boolean) d.get("weekly"), numOr(d.get("offset"), 0), numOr(d.get("limit"), 50)));
    }

    @Tag(name = "/expeditionBoss/" + ApiConstant.LATEST)
    @Operation(summary = "GM重置玩家当日/本周次数")
    @PostMapping("/" + ApiConstant.LATEST + "/resetUsage")
    public ResultBody<Integer> resetUsage(@RequestBody SubmitBody<Map<String, Object>> request) {
        Map<String, Object> d = request.getData();
        return ResultBody.success(request, service.resetUsage(numOr(d.get("cid"), 0),
                str(d.get("bossType")), Boolean.TRUE.equals(d.get("weekly")), operator()));
    }

    @Tag(name = "/expeditionBoss/" + ApiConstant.LATEST)
    @Operation(summary = "远征击杀审计（多维筛选，含逐人伤害占比）")
    @PostMapping("/" + ApiConstant.LATEST + "/getKillLog")
    public ResultBody<List<ExpeditionBossQueryStore.KillRow>> getKillLog(@RequestBody SubmitBody<Map<String, Object>> request) {
        Map<String, Object> d = request.getData();
        return ResultBody.success(request, service.queryKills(
                num(d.get("worldId")), num(d.get("channelId")), str(d.get("expeditionType")),
                str(d.get("bossName")), num(d.get("leaderCid")), str(d.get("leaderName")),
                num(d.get("killerCid")), str(d.get("killerName")), num(d.get("mvpCid")),
                str(d.get("from")), str(d.get("to")), numOr(d.get("offset"), 0), numOr(d.get("limit"), 50)));
    }

    @Tag(name = "/expeditionBoss/" + ApiConstant.LATEST)
    @Operation(summary = "远征事件审计（进入/退出/超时/失败/击杀）")
    @PostMapping("/" + ApiConstant.LATEST + "/getEvents")
    public ResultBody<List<ExpeditionBossQueryStore.EventRow>> getEvents(@RequestBody SubmitBody<Map<String, Object>> request) {
        Map<String, Object> d = request.getData();
        return ResultBody.success(request, service.queryEvents(
                str(d.get("expeditionType")), num(d.get("characterId")), str(d.get("characterName")),
                str(d.get("eventType")), str(d.get("from")), str(d.get("to")),
                numOr(d.get("offset"), 0), numOr(d.get("limit"), 50)));
    }

    @Tag(name = "/expeditionBoss/" + ApiConstant.LATEST)
    @Operation(summary = "GM操作审计")
    @PostMapping("/" + ApiConstant.LATEST + "/getOps")
    public ResultBody<List<ExpeditionBossQueryStore.OpRow>> getOps(@RequestBody SubmitBody<Map<String, Object>> request) {
        Map<String, Object> d = request.getData();
        return ResultBody.success(request, service.queryOps(
                str(d.get("operator")), str(d.get("expeditionType")), str(d.get("from")), str(d.get("to")),
                numOr(d.get("offset"), 0), numOr(d.get("limit"), 50)));
    }

    @Tag(name = "/expeditionBoss/" + ApiConstant.LATEST)
    @Operation(summary = "统计（按类型或Boss聚合次数/耗时/参与人数）")
    @GetMapping("/" + ApiConstant.LATEST + "/getStats")
    public ResultBody<List<ExpeditionBossQueryStore.StatRow>> getStats(
            @RequestParam(name = "groupBy", defaultValue = "type") String groupBy,
            @RequestParam(name = "from", required = false) String from,
            @RequestParam(name = "to", required = false) String to) {
        return ResultBody.success(service.queryStats(groupBy, from, to));
    }

    private static String str(Object o) { return o == null ? null : String.valueOf(o); }
    private static Integer num(Object o) {
        if (o == null) return null;
        try { return ((Number) o).intValue(); } catch (Exception e) { return null; }
    }
    private static int numOr(Object o, int def) { Integer v = num(o); return v == null ? def : v; }
}
