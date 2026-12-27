package org.gms.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AllArgsConstructor;
import org.gms.constants.api.ApiConstant;
import org.gms.dao.entity.WeatherBehaviorRuleDO;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.SubmitBody;
import org.gms.service.WeatherBehaviorService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 天气系统 3.0 行为与全职业战斗规则 Web 管理接口。 */
@RestController
@AllArgsConstructor
@RequestMapping("/weatherBehavior")
public class WeatherBehaviorController {
    private final WeatherBehaviorService weatherBehaviorService;

    @Tag(name = "/weatherBehavior/" + ApiConstant.LATEST)
    @Operation(summary = "天气行为与战斗规则列表")
    @GetMapping("/{v}/list")
    public ResultBody<List<WeatherBehaviorRuleDO>> list(@PathVariable("v") String v) {
        return ResultBody.success(weatherBehaviorService.list());
    }

    @Tag(name = "/weatherBehavior/" + ApiConstant.LATEST)
    @Operation(summary = "保存天气行为与战斗规则并全服热推")
    @PostMapping("/{v}/save")
    public ResultBody<WeatherBehaviorRuleDO> save(@PathVariable("v") String v,
                                                  @RequestBody SubmitBody<WeatherBehaviorRuleDO> request) {
        return ResultBody.success(weatherBehaviorService.save(request.getData()));
    }

    @Tag(name = "/weatherBehavior/" + ApiConstant.LATEST)
    @Operation(summary = "热重载天气行为规则并全服同步 0x374A")
    @PostMapping("/{v}/reload")
    public ResultBody<Object> reload(@PathVariable("v") String v) {
        weatherBehaviorService.reloadAndBroadcast();
        return ResultBody.success(null);
    }
}
