package org.gms.management;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import lombok.RequiredArgsConstructor;
import org.gms.exception.BizException;
import org.gms.management.InventoryAdminService.Change;
import org.gms.management.InventoryAdminService.Operation;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.SubmitBody;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;

/** 路由分别绑定背包查询、物品编辑、装备编辑和移除权限。客户端不能选择服务端操作类型。 */
@RestController
@RequestMapping("/management/v1/inventory")
@RequiredArgsConstructor
public class InventoryAdminController {
    private final InventoryAdminService service;
    private static final JsonMapper REQUESTS = JsonMapper.builder()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS).build();

    @GetMapping("/characters")
    public ResultBody<InventoryAdminService.Page> characters(
            @RequestParam(name = "characterId", required = false) Integer characterId,
            @RequestParam(name = "characterName", defaultValue = "") String characterName,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "pageSize", defaultValue = "20") int pageSize) {
        AdminAssetAudit.target("character", characterId);
        return ResultBody.success(service.characters(characterId, characterName, page, pageSize));
    }

    @GetMapping("/items")
    public ResultBody<InventoryAdminService.Inventory> items(@RequestParam("characterId") int characterId,
                                                           @RequestParam("inventoryType") int inventoryType) {
        AdminAssetAudit.target("character", characterId);
        return ResultBody.success(service.items(characterId, inventoryType));
    }

    @PostMapping(value = "/edit", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResultBody<Boolean> edit(@RequestBody byte[] body) {
        return update(body, Operation.EDIT);
    }

    @PostMapping(value = "/equipment", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResultBody<Boolean> equipment(@RequestBody byte[] body) {
        return update(body, Operation.EQUIPMENT);
    }

    @PostMapping(value = "/remove", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResultBody<Boolean> remove(@RequestBody byte[] body) {
        return update(body, Operation.REMOVE);
    }

    private ResultBody<Boolean> update(byte[] body, Operation operation) {
        if (body == null || body.length > 8192) throw BizException.illegalArgument();
        SubmitBody<Change> request;
        try {
            request = REQUESTS.readValue(body, new TypeReference<>() {});
        } catch (IOException e) {
            throw BizException.illegalArgument();
        }
        if (request == null || request.getData() == null) throw BizException.illegalArgument();
        Change change = request.getData();
        AdminAssetAudit.target("character", change.characterId());
        AdminAssetAudit.target("item", change.id());
        service.change(operation, change);
        return ResultBody.success(request, true);
    }
}
