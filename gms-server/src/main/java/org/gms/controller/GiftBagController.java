package org.gms.controller;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AllArgsConstructor;
import org.gms.constants.api.ApiConstant;
import org.gms.dao.entity.GiftBagDO;
import org.gms.exception.BizException;
import org.gms.management.GiftBagAdminService;
import org.gms.management.GiftBagAdminService.Form;
import org.gms.model.dto.ResultBody;
import org.gms.service.GiftBagService;
import org.gms.service.UserDetailsImpl;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 礼包管理：配置绑定物品、兑换时间/永久、赞助商店售价。CDK 与赞助商店共用礼包。
 */
@RestController
@AllArgsConstructor
@RequestMapping("/giftbag")
public class GiftBagController {
    private final GiftBagService giftBagService;
    private final GiftBagAdminService writes;
    private static final JsonMapper JSON = JsonMapper.builder()
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .build();

    @JsonIgnoreProperties({"createBy", "createTime", "updateTime"})
    private record Legacy(Long id, String name, String remark, String rewardJson, Integer exchangeMode,
                          String exchangeStart, String exchangeEnd, Integer sponsorPrice, Integer enabled) {}

    @Tag(name = "/giftbag/" + ApiConstant.LATEST)
    @Operation(summary = "礼包列表")
    @GetMapping("/" + ApiConstant.LATEST + "/list")
    public ResultBody<List<GiftBagDO>> list() { return ResultBody.success(giftBagService.listBags()); }

    @Tag(name = "/giftbag/" + ApiConstant.LATEST)
    @Operation(summary = "保存礼包")
    @PostMapping("/" + ApiConstant.LATEST + "/save")
    public ResultBody<GiftBagDO> save(@RequestBody JsonNode body, @AuthenticationPrincipal UserDetailsImpl actor) {
        // 兼容旧客户端请求拦截器包装的 data 和原始对象，不信任前端传入的创建人。
        if (actor == null || body == null || !body.isObject()) throw BizException.illegalArgument();
        try {
            Legacy input = JSON.treeToValue(body.has("data") ? body.get("data") : body, Legacy.class);
            if (input == null) throw BizException.illegalArgument();
            Form form = new Form(input.id(), null, input.name(), input.remark() == null ? "" : input.remark(),
                    input.rewardJson(), input.exchangeMode() == null ? 1 : input.exchangeMode(),
                    date(input.exchangeStart()), date(input.exchangeEnd()), input.sponsorPrice() == null ? 0 : input.sponsorPrice());
            return ResultBody.success(writes.legacySave(form, input.enabled(), actor.getUsername()));
        } catch (JsonProcessingException invalid) {
            throw BizException.illegalArgument();
        }
    }

    private static String date(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    @Tag(name = "/giftbag/" + ApiConstant.LATEST)
    @Operation(summary = "删除礼包")
    @DeleteMapping("/" + ApiConstant.LATEST + "/delete/{id}")
    public ResultBody<Void> delete(@PathVariable("id") Long id) { writes.legacyRemove(id); return ResultBody.success(); }

    @Tag(name = "/giftbag/" + ApiConstant.LATEST)
    @Operation(summary = "启用/停用")
    @PostMapping("/" + ApiConstant.LATEST + "/toggle/{id}")
    public ResultBody<Void> toggle(@PathVariable("id") Long id) { writes.legacyToggle(id); return ResultBody.success(); }
}
