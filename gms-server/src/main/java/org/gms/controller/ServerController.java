package org.gms.controller;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AllArgsConstructor;
import org.gms.constants.api.ApiConstant;
import org.gms.constants.net.ServerConstants;
import org.gms.exception.BizException;
import org.gms.model.dto.ChannelListRtnDTO;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.ServerShutdownDTO;
import org.gms.model.dto.SubmitBody;
import org.gms.net.server.Server;
import org.gms.service.ServerService;
import org.gms.service.ServerService.ListenerStatus;
import org.gms.service.UserDetailsImpl;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@AllArgsConstructor
@RequestMapping("/server")
public class ServerController {
    private final ApplicationContext applicationContext;
    private final ServerService serverService;

    public record ListenerChange(String revision) {}
    public record ListenerDelay(String revision, JsonNode minutes) {}

    @GetMapping("/" + ApiConstant.LATEST + "/listeners")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultBody<ListenerStatus> listeners() {
        return ResultBody.success(serverService.listeners());
    }

    @PostMapping("/" + ApiConstant.LATEST + "/listeners/start")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultBody<ListenerStatus> startListeners(@RequestBody SubmitBody<ListenerChange> request) {
        return ResultBody.success(request, serverService.changeListeners(true, revision(request)));
    }

    @PostMapping("/" + ApiConstant.LATEST + "/listeners/stop")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultBody<ListenerStatus> stopListeners(@RequestBody SubmitBody<ListenerChange> request) {
        return ResultBody.success(request, serverService.changeListeners(false, revision(request)));
    }

    @PostMapping("/" + ApiConstant.LATEST + "/listeners/schedule")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultBody<ListenerStatus> schedulePause(@RequestBody SubmitBody<ListenerDelay> request,
                                                    @AuthenticationPrincipal UserDetailsImpl actor) {
        validate(request);
        var form = request.getData();
        if (form.revision() == null || form.revision().isBlank() || form.minutes() == null
                || !form.minutes().isIntegralNumber() || !form.minutes().canConvertToInt()) throw BizException.illegalArgument();
        return ResultBody.success(request, serverService.schedulePause(form.revision(), form.minutes().intValue(), actor));
    }

    @PostMapping("/" + ApiConstant.LATEST + "/listeners/cancel")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultBody<ListenerStatus> cancelPause(@RequestBody SubmitBody<ListenerChange> request) {
        return ResultBody.success(request, serverService.cancelPause(revision(request)));
    }

    private static String revision(SubmitBody<ListenerChange> request) {
        validate(request);
        String revision = request.getData().revision();
        if (revision == null || revision.isBlank()) throw BizException.illegalArgument();
        return revision;
    }

    private static void validate(SubmitBody<?> request) {
        if (request == null || request.getData() == null || request.getRequestId() == null
                || !request.getRequestId().matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")) {
            throw BizException.illegalArgument();
        }
    }

    @Tag(name = "/server/" + ApiConstant.LATEST)
    @Operation(summary = "停止所有")
    @GetMapping("/" + ApiConstant.LATEST + "/shutdown")
    public void shutdown() {
        // 这里只能触发destroy，但服务不能正常停止
        SpringApplication.exit(applicationContext);
        // 这里才能正常的停止
        System.exit(0);
    }

    @Tag(name = "/server/" + ApiConstant.LATEST)
    @Operation(summary = "停止服务")
    @GetMapping("/" + ApiConstant.LATEST + "/stopServer")
    public ResultBody<Object> stopServer() {
        Server.getInstance().shutdownInternal(false);
        return ResultBody.success();
    }

    @Tag(name = "/server/" + ApiConstant.LATEST)
    @Operation(summary = "自定义停止服务")
    @PostMapping("/" + ApiConstant.LATEST + "/stopServerWithMsgAndInternal")
    public ResultBody<Object> stopServerWithMsgAndInternal(
            @Parameter(
                    name = "stopConfigData", in = ParameterIn.DEFAULT, required = true,
                    description = "停服请求参数：包含停服自定义消息，停服倒计时(单位：分钟)"
            )
            @RequestBody SubmitBody<ServerShutdownDTO> request) {
        System.out.println(request.getData());
        Server.getInstance().shutdownWithMsgAndInternal(request.getData());
        return ResultBody.success();
    }

    @Tag(name = "/server/" + ApiConstant.LATEST)
    @Operation(summary = "启动服务")
    @GetMapping("/" + ApiConstant.LATEST + "/startServer")
    public ResultBody<Object> startServer() {
        Server.getInstance().init();
        return ResultBody.success();
    }

    @Tag(name = "/server/" + ApiConstant.LATEST)
    @Operation(summary = "重启服务")
    @GetMapping("/" + ApiConstant.LATEST + "/restartServer")
    public ResultBody<Object> restartServer() {
        Server.getInstance().shutdownInternal(true);
        return ResultBody.success();
    }

    @Tag(name = "/server/" + ApiConstant.LATEST)
    @Operation(summary = "查询服务状态")
    @GetMapping("/" + ApiConstant.LATEST + "/online")
    public ResultBody<Boolean> online() {
        return ResultBody.success(Server.getInstance().isOnline());
    }

    @Tag(name = "/server/" + ApiConstant.LATEST)
    @Operation(summary = "大区列表")
    @GetMapping("/" + ApiConstant.LATEST + "/world/list")
    public ResultBody<Object> worldList() {
        return ResultBody.success(serverService.worldList());
    }

    @Tag(name = "/server/" + ApiConstant.LATEST)
    @Operation(summary = "频道列表")
    @GetMapping("/" + ApiConstant.LATEST + "/channel/list")
    public ResultBody<List<ChannelListRtnDTO>> channelList(@RequestParam int worldId) {
        return ResultBody.success(serverService.channelList(worldId));
    }

    @Tag(name = "/server/" + ApiConstant.LATEST)
    @Operation(summary = "查询版本号")
    @GetMapping("/" + ApiConstant.LATEST + "/version")
    public ResultBody<String> version() {
        return ResultBody.success(ServerConstants.BEI_DOU_VERSION);
    }
}
