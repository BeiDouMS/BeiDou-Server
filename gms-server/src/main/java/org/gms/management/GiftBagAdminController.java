package org.gms.management;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import lombok.RequiredArgsConstructor;
import org.gms.management.GiftBagAdminService.Form;
import org.gms.management.GiftBagAdminService.Page;
import org.gms.management.GiftBagAdminService.Switch;
import org.gms.management.GiftBagAdminService.Target;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.SubmitBody;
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
import java.util.regex.Pattern;

@RestController
@RequestMapping("/management/v1/giftbags")
@RequiredArgsConstructor
public class GiftBagAdminController {
    private static final Pattern UUID = Pattern.compile("[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}");
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();
    private final GiftBagAdminService service;

    @GetMapping("/list")
    public ResultBody<Page> list(@RequestParam(name = "search", defaultValue = "") String search,
                                 @RequestParam(name = "enabled", required = false) Integer enabled,
                                 @RequestParam(name = "page", defaultValue = "1") int page,
                                 @RequestParam(name = "size", defaultValue = "20") int size) {
        return ResultBody.success(service.list(search, enabled, page, size));
    }

    @PostMapping(value = "/create", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResultBody<Long> create(@RequestBody byte[] body,
                                   @AuthenticationPrincipal UserDetailsImpl user) {
        if (user == null) throw GiftBagAdminService.error("denied");
        var request = parse(body, Form.class);
        long id = service.create(request.getData(), user.getUsername());
        AdminAssetAudit.target("bag", id);
        return ResultBody.success(request, id);
    }

    @PostMapping(value = "/edit", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResultBody<Long> edit(@RequestBody byte[] body) {
        var request = parse(body, Form.class);
        Form form = request.getData();
        AdminAssetAudit.target("bag", form.id());
        return ResultBody.success(request, service.edit(form));
    }

    @PostMapping(value = "/toggle", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResultBody<Long> toggle(@RequestBody byte[] body) {
        var request = parse(body, Switch.class);
        Switch change = request.getData();
        AdminAssetAudit.target("bag", change.id());
        return ResultBody.success(request, service.toggle(change));
    }

    @PostMapping(value = "/remove", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResultBody<Long> remove(@RequestBody byte[] body) {
        var request = parse(body, Target.class);
        Target target = request.getData();
        AdminAssetAudit.target("bag", target.id());
        return ResultBody.success(request, service.remove(target));
    }

    // 直接解析信封，避免默认对象转换先覆盖重复 ID 或截断小数价格。
    static <T> SubmitBody<T> parse(byte[] body, Class<T> type) {
        if (body == null || body.length > 65536) throw GiftBagAdminService.error("invalid");
        try {
            SubmitBody<T> request = JSON.readValue(body, JSON.getTypeFactory().constructParametricType(SubmitBody.class, type));
            if (request == null || request.getRequestId() == null || !UUID.matcher(request.getRequestId()).matches()
                    || request.getData() == null) throw GiftBagAdminService.error("invalid");
            return request;
        } catch (IOException invalid) {
            throw GiftBagAdminService.error("invalid");
        }
    }
}
