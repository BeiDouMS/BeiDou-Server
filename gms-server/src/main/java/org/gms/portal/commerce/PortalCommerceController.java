package org.gms.portal.commerce;

import lombok.RequiredArgsConstructor;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.SubmitBody;
import org.gms.portal.PortalLimits;
import org.gms.portal.PortalOwnership;
import org.gms.portal.commerce.Commerce.Catalog;
import org.gms.portal.commerce.Commerce.OrderView;
import org.gms.portal.commerce.Commerce.Page;
import org.gms.portal.commerce.Commerce.Purchase;
import org.gms.portal.commerce.Commerce.Redemption;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/portal/v1/commerce")
public class PortalCommerceController {
    private final CommerceService service;
    private final PortalOwnership ownership;
    private final PortalLimits limits;

    private void limit(boolean write) {
        int owner = ownership.accountId();
        limits.check((write ? "commerce-write:" : "commerce-read:") + owner, write ? 30 : 120);
    }

    @GetMapping("/catalog")
    public ResultBody<Catalog> catalog(@RequestParam("characterId") int characterId) {
        limit(false);
        return ResultBody.success(service.catalog(characterId));
    }

    @PostMapping("/orders")
    public ResultBody<OrderView> purchase(@RequestBody SubmitBody<Purchase> request) {
        limit(true);
        return ResultBody.success(request, service.purchase(request.getData()));
    }

    @PostMapping("/cdk")
    public ResultBody<OrderView> redeem(@RequestBody SubmitBody<Redemption> request) {
        limit(true);
        return ResultBody.success(request, service.redeem(request.getData()));
    }

    @GetMapping("/orders")
    public ResultBody<Page<OrderView>> history(@RequestParam("characterId") int characterId,
                                              @RequestParam(name = "page", defaultValue = "1") int page,
                                              @RequestParam(name = "size", defaultValue = "20") int size) {
        limit(false);
        return ResultBody.success(service.history(characterId, page, size));
    }

    @PostMapping("/orders/{orderNo}/cancel")
    public ResultBody<OrderView> cancel(@PathVariable("orderNo") String no, @RequestBody SubmitBody<Void> request) {
        limit(true);
        return ResultBody.success(request, service.cancel(no));
    }

    @PostMapping("/orders/{orderNo}/deliver")
    public ResultBody<OrderView> deliver(@PathVariable("orderNo") String no, @RequestBody SubmitBody<Void> request) {
        limit(true);
        return ResultBody.success(request, service.claim(no));
    }
}
