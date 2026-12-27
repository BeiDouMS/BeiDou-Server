package org.gms.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.gms.constants.api.ApiConstant;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.launcher.LauncherBootstrapRtnDTO;
import org.gms.service.LauncherBootstrapService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 启动器免鉴权公开接口（供 MapleLauncher.exe 启动拉取聚合信息与维护状态轮询）。
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/public/launcher")
public class LauncherPublicController {
    private final LauncherBootstrapService bootstrapService;

    @Tag(name = "/public/launcher/" + ApiConstant.LATEST)
    @Operation(summary = "启动器聚合初始化接口（版本、公告、海报、线路、维护状态、补丁清单URL）")
    @GetMapping("/" + ApiConstant.LATEST + "/bootstrap")
    public ResultBody<LauncherBootstrapRtnDTO> bootstrap(
            @RequestParam(defaultValue = "stable") String channel,
            @RequestParam(required = false) String clientVersion,
            HttpServletRequest request) {
        String origin = resolveRequestOrigin(request);
        return ResultBody.success(bootstrapService.bootstrap(channel, clientVersion, origin));
    }

    @Tag(name = "/public/launcher/" + ApiConstant.LATEST)
    @Operation(summary = "启动器轻量状态轮询（维护倒计时与开服状态）")
    @GetMapping("/" + ApiConstant.LATEST + "/status")
    public ResultBody<Map<String, Object>> status(@RequestParam(defaultValue = "stable") String channel) {
        return ResultBody.success(bootstrapService.status(channel));
    }

    private String resolveRequestOrigin(HttpServletRequest req) {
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
