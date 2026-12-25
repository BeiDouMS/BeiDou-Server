package org.gms.management;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.type.LogicalType;
import lombok.RequiredArgsConstructor;
import org.gms.management.AccountAdminService.Action;
import org.gms.management.AccountAdminService.Change;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.SubmitBody;
import org.gms.service.UserDetailsImpl;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;

@RestController
@RequestMapping("/management/v1/accounts")
@RequiredArgsConstructor
public class AccountAdminController {
    private final AccountAdminService service;

    private static final JsonMapper REQUESTS = JsonMapper.builder()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .withCoercionConfig(LogicalType.Textual, cfg -> cfg
                    .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail))
            .build();

    @GetMapping("/{id}")
    public ResultBody<AccountAdminService.View> view(@PathVariable("id") int id,
                                                     @AuthenticationPrincipal UserDetailsImpl actor) {
        AdminAssetAudit.target("account", id);
        return ResultBody.success(service.view(id, actor));
    }

    @PostMapping(value = "/edit", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResultBody<Boolean> edit(@RequestBody byte[] body, @AuthenticationPrincipal UserDetailsImpl actor) {
        return write(Action.EDIT, body, actor);
    }

    @PostMapping(value = "/reset", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResultBody<Boolean> reset(@RequestBody byte[] body, @AuthenticationPrincipal UserDetailsImpl actor) {
        return write(Action.RESET, body, actor);
    }

    @PostMapping(value = "/ban", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResultBody<Boolean> ban(@RequestBody byte[] body, @AuthenticationPrincipal UserDetailsImpl actor) {
        return write(Action.BAN, body, actor);
    }

    @PostMapping(value = "/unban", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResultBody<Boolean> unban(@RequestBody byte[] body, @AuthenticationPrincipal UserDetailsImpl actor) {
        return write(Action.UNBAN, body, actor);
    }

    @PostMapping(value = "/remove", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResultBody<Boolean> remove(@RequestBody byte[] body, @AuthenticationPrincipal UserDetailsImpl actor) {
        return write(Action.REMOVE, body, actor);
    }

    private ResultBody<Boolean> write(Action action, byte[] body, UserDetailsImpl actor) {
        if (body == null || body.length > 8192) throw AccountAdminService.error("invalid");
        SubmitBody<Change> request;
        try {
            request = REQUESTS.readValue(body, new TypeReference<>() {});
        } catch (IOException invalid) {
            // Jackson 错误可能带出凭据或请求片段，不透传原始异常。
            throw AccountAdminService.error("invalid");
        }
        if (request == null || request.getData() == null || request.getRequestId() == null
                || !request.getRequestId().matches("[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}")) {
            throw AccountAdminService.error("invalid");
        }
        AdminAssetAudit.target("account", request.getData().id());
        service.change(action, request.getData(), actor);
        return ResultBody.success(request, true);
    }
}
