package org.gms.controller;


import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.mybatisflex.core.paginate.Page;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AllArgsConstructor;
import org.gms.constants.api.ApiConstant;
import org.gms.dao.entity.CommandInfoDO;
import org.gms.exception.BizException;
import org.gms.management.AccessService;
import org.gms.management.AdminPermissions;
import org.gms.model.dto.CommandReqDTO;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.SubmitBody;
import org.gms.service.CommandService;
import org.gms.service.UserDetailsImpl;
import org.gms.util.I18nUtil;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.regex.Pattern;

@RestController
@AllArgsConstructor
@RequestMapping("/command")
public class CommandController {
    private static final Pattern UUID = Pattern.compile("[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}");
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();
    private final CommandService commandService;
    private final AccessService access;

    @Tag(name = "/command/" + ApiConstant.LATEST)
    @Operation(summary = "查询命令库所有指令与状态")
    @PostMapping("/" + ApiConstant.LATEST + "/getCommandListFromDB")
    public ResultBody<Page<CommandReqDTO>> getCommandListFromDB(@RequestBody SubmitBody<CommandReqDTO> submitBody) {
        return ResultBody.success(commandService.getCommandListFromDB(submitBody.getData()));
    }

    @Tag(name = "/command/" + ApiConstant.LATEST)
    @Operation(summary = "更新单条指令的权限等级和启用状态")
    @PostMapping(value = "/" + ApiConstant.LATEST + "/updateCommand", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResultBody<CommandInfoDO> updateCommand(@RequestBody byte[] body, @AuthenticationPrincipal UserDetailsImpl user) {
        if (user == null || user.getId() == null || !access.permissions(user.getId()).can(AdminPermissions.ROOT)) {
            throw new BizException(403, I18nUtil.getExceptionMessage("adminweb.denied"));
        }
        var request = parse(body);
        return ResultBody.success(request, commandService.updateCommand(request.getData()));
    }

    // 拒绝重复字段、小数等级、隐式布尔转换和多余的命令执行参数。
    static SubmitBody<CommandService.Edit> parse(byte[] body) {
        if (body != null && body.length <= 4096) {
            try {
                SubmitBody<CommandService.Edit> request = JSON.readValue(body, new TypeReference<>() {});
                if (request != null && request.getData() != null && request.getRequestId() != null
                        && UUID.matcher(request.getRequestId()).matches()) return request;
            } catch (IOException invalid) {
                // 不向调用方回显请求原文。
            }
        }
        throw new BizException(I18nUtil.getExceptionMessage("COMMAND_EDIT_INVALID"));
    }

    //重载事件
    @Tag(name = "/command/" + ApiConstant.LATEST)
    @Operation(summary = "复用GM命令代码进行重载事件")
    @GetMapping("/" + ApiConstant.LATEST + "/reloadEventsByGMCommand")
    public ResultBody reloadEventsByGMCommand() {
        commandService.reloadEventsByGMCommand();
        return ResultBody.success();
    }
    //重装传送点
    @Tag(name = "/command/" + ApiConstant.LATEST)
    @Operation(summary = "复用GM命令代码进行重装传送点")
    @GetMapping("/" + ApiConstant.LATEST + "/reloadPortalsByGMCommand")
    public ResultBody reloadPortalsByGMCommand() {
        commandService.reloadPortalsByGMCommand();
        return ResultBody.success();
    }

    //重装地图
    @Tag(name = "/command/" + ApiConstant.LATEST)
    @Operation(summary = "复用GM命令代码进行重装地图")
    @GetMapping("/" + ApiConstant.LATEST + "/reloadMapsByGMCommand")
    public ResultBody reloadMapsByGMCommand() {
        commandService.reloadMapsByGMCommand();
        return ResultBody.success();
    }


}
