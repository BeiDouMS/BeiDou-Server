package org.gms.portal.commerce;

import lombok.RequiredArgsConstructor;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/management/v1/commerce")
public class ManagementCommerceController {
    private final CommerceService service;

    @GetMapping("/products")
    public ResultBody<List<Product>> products() {
        return ResultBody.success(service.products());
    }

    @PostMapping("/products")
    public ResultBody<Product> save(@RequestBody SubmitBody<Product> request) {
        return ResultBody.success(request, service.save(request.getData()));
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
