package org.gms.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.gms.constants.api.ApiConstant;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.SubmitBody;
import org.gms.service.BossDropSettings;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequiredArgsConstructor
@RequestMapping("/expeditionBoss")
@Tag(name = "/expeditionBoss/" + ApiConstant.LATEST)
public class BossDropController {
    private final BossDropSettings settings;

    @Operation(summary = "首领掉落分配与修订版本")
    @GetMapping("/" + ApiConstant.LATEST + "/getDropRules")
    public ResultBody<BossDropSettings.View> getDropRules() {
        return ResultBody.success(settings.list());
    }

    @Operation(summary = "修改首领掉落分配")
    @PostMapping("/" + ApiConstant.LATEST + "/setDropRule")
    public ResultBody<Boolean> setDropRule(@RequestBody SubmitBody<Map<String, Object>> request) {
        settings.change(request.getData(), false, SecurityContextHolder.getContext().getAuthentication().getName());
        return ResultBody.success(request, true);
    }

    @Operation(summary = "恢复继承的首领掉落分配")
    @PostMapping("/" + ApiConstant.LATEST + "/resetDropRule")
    public ResultBody<Boolean> resetDropRule(@RequestBody SubmitBody<Map<String, Object>> request) {
        settings.change(request.getData(), true, SecurityContextHolder.getContext().getAuthentication().getName());
        return ResultBody.success(request, true);
    }
}
