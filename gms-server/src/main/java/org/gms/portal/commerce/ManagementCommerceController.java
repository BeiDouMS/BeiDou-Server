package org.gms.portal.commerce;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import lombok.RequiredArgsConstructor;
import org.gms.exception.BizException;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.SubmitBody;
import org.gms.portal.commerce.Commerce.Action;
import org.gms.portal.commerce.Commerce.Audit;
import org.gms.portal.commerce.Commerce.Collection;
import org.gms.portal.commerce.Commerce.OrderView;
import org.gms.portal.commerce.Commerce.Page;
import org.gms.portal.commerce.Commerce.Product;
import org.gms.portal.commerce.Commerce.Review;
import org.gms.portal.commerce.Commerce.Summary;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/management/v1/commerce")
public class ManagementCommerceController {
    private final CommerceService service;
    private static final JsonMapper PUBLISH_JSON = JsonMapper.builder()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                    DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .build();

    @GetMapping("/products")
    public ResultBody<List<Product>> products() {
        return ResultBody.success(service.products());
    }

    @PostMapping("/products")
    public ResultBody<Product> save(@RequestBody SubmitBody<Product> request) {
        return ResultBody.success(request, service.saveDraft(request.getData()));
    }

    @PostMapping(value = "/products/publish", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResultBody<Product> publish(@RequestBody byte[] body) {
        if (body == null || body.length > 8192) throw BizException.illegalArgument();
        SubmitBody<JsonNode> request;
        Product product;
        try {
            request = PUBLISH_JSON.readValue(body, new TypeReference<>() {});
            // 先检查原始 JSON，防止 Product.enabled 的默认 false 被误用为下架指令。
            if (request == null || request.getRequestId() == null ||
                    !request.getRequestId().matches("[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}") ||
                    request.getData() == null || !request.getData().path("enabled").isBoolean()) {
                throw BizException.illegalArgument();
            }
            product = PUBLISH_JSON.treeToValue(request.getData(), Product.class);
        } catch (IOException invalid) {
            throw BizException.illegalArgument();
        }
        return ResultBody.success(request, service.save(product));
    }

    @GetMapping("/orders")
    public ResultBody<Page<OrderView>> orders(@RequestParam(name = "characterId", required = false) Integer cid,
                                             @RequestParam(name = "status", required = false) String status,
                                             @RequestParam(name = "orderNo", required = false) String no,
                                             @RequestParam(name = "page", defaultValue = "1") int page,
                                             @RequestParam(name = "size", defaultValue = "20") int size) {
        return ResultBody.success(service.all(cid, status, no, page, size));
    }

    @PostMapping("/orders/{orderNo}/receive")
    public ResultBody<OrderView> receive(@PathVariable("orderNo") String no, @RequestBody SubmitBody<Collection> request) {
        return ResultBody.success(request, service.receive(no, request.getData()));
    }

    @PostMapping("/orders/{orderNo}/review")
    public ResultBody<OrderView> review(@PathVariable("orderNo") String no, @RequestBody SubmitBody<Review> request) {
        return ResultBody.success(request, service.review(no, request.getData()));
    }

    @PostMapping("/orders/{orderNo}/deliver")
    public ResultBody<OrderView> deliver(@PathVariable("orderNo") String no, @RequestBody SubmitBody<Action> request) {
        return ResultBody.success(request, service.fulfill(no, request.getData()));
    }

    @GetMapping("/orders/{orderNo}/audit")
    public ResultBody<List<Audit>> audit(@PathVariable("orderNo") String no) {
        return ResultBody.success(service.history(no));
    }

    @GetMapping("/reconciliation")
    public ResultBody<List<Summary>> reconciliation() {
        return ResultBody.success(service.reconciliation());
    }
}
