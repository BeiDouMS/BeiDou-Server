package org.gms.management;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import lombok.RequiredArgsConstructor;
import org.gms.exception.BizException;
import org.gms.exception.BizExceptionEnum;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.SubmitBody;
import org.gms.server.artisan.ArtisanAdminService;
import org.gms.service.UserDetailsImpl;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** AdminPolicy 在调用前校验游戏岗位并登记管理审计。原流水决定重试对象与奖励。 */
@RestController
@RequestMapping("/management/v1/artisan")
@RequiredArgsConstructor
public class ArtisanAdminController {
    private static final JsonMapper REQUESTS = JsonMapper.builder()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private final ArtisanAdminService service;

    @GetMapping("/rules")
    public ResultBody<Map<String, Object>> rules() {
        return ResultBody.success(invoke(service::rules));
    }

    @GetMapping("/snapshot")
    public ResultBody<Map<String, Object>> snapshot(@RequestParam("characterId") int characterId) {
        if (characterId <= 0) throw BizException.illegalArgument();
        AdminAssetAudit.target("character", characterId);
        return ResultBody.success(invoke(() -> service.snapshot(characterId)));
    }

    @GetMapping("/audit")
    public ResultBody<List<Map<String, Object>>> audit(@RequestParam("characterId") int characterId,
            @RequestParam(name = "limit", defaultValue = "50") int limit) {
        if (characterId <= 0 || limit < 1 || limit > 100) throw BizException.illegalArgument();
        AdminAssetAudit.target("character", characterId);
        return ResultBody.success(invoke(() -> service.audit(characterId, limit)));
    }

    @GetMapping("/simulate")
    public ResultBody<Map<String, Object>> simulate(@RequestParam("days") int days, @RequestParam("party") boolean party) {
        if (days < 1 || days > 5) throw BizException.illegalArgument();
        return ResultBody.success(invoke(() -> service.simulate(days, party)));
    }

    @PostMapping(value = "/retry", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResultBody<Map<String, Object>> retry(@RequestBody byte[] body, @AuthenticationPrincipal UserDetailsImpl user) {
        if (user == null || user.getId() == null || user.getId() <= 0 || body == null || body.length > 2048) {
            throw BizException.illegalArgument();
        }
        JsonNode request;
        try {
            request = REQUESTS.readTree(body);
        } catch (IOException ex) {
            throw BizException.illegalArgument();
        }
        if (request == null || !request.isObject() || request.size() != 2
                || !request.path("requestId").isTextual() || !request.path("data").isObject()) {
            throw BizException.illegalArgument();
        }
        JsonNode data = request.get("data");
        String requestId = request.get("requestId").textValue();
        String settlementId = data.path("settlementId").textValue();
        String reason = data.path("reason").textValue();
        if (!requestId.matches("[a-zA-Z0-9_-]{1,64}") || data.size() != 2
                || settlementId == null || !settlementId.matches("[0-9a-f]{32}")
                || reason == null || reason.isBlank() || reason.length() > 80
                || reason.codePoints().anyMatch(Character::isISOControl)) {
            throw BizException.illegalArgument();
        }
        Map<String, Object> result = invoke(() -> service.retry(settlementId, user.getId(), reason.strip()));
        AdminAssetAudit.target("character", result.get("characterId"));
        return ResultBody.success(new SubmitBody<>(requestId, null), result);
    }

    private static <T> T invoke(Supplier<T> action) {
        try {
            return action.get();
        } catch (IllegalArgumentException ex) {
            throw BizException.illegalArgument();
        } catch (IllegalStateException ex) {
            throw new BizException(BizExceptionEnum.SERVER_BUSY);
        }
    }
}
