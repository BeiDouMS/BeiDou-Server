package org.gms.management;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.gms.dao.mapper.CdkAdminMapper.Bag;
import org.gms.dao.mapper.CdkAdminMapper.Batch;
import org.gms.dao.mapper.CdkAdminMapper.Code;
import org.gms.management.CdkAdminService.*;
import org.gms.model.dto.ResultBody;
import org.gms.service.UserDetailsImpl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static org.gms.management.CdkAdminService.error;
import static org.gms.management.CdkAdminService.id;
import static org.gms.management.CdkAdminService.parse;

/** AdminPolicy 按接口限制操作。查看明文和导出还要校验本人具有查看权限。 */
@RestController
@RequiredArgsConstructor
@RequestMapping(value = "/management/v1/cdk", consumes = MediaType.APPLICATION_JSON_VALUE)
public class CdkAdminController {
    private final CdkAdminService service;
    private final AccessService access;

    @PostMapping("/list")
    public ResultBody<Page<Batch>> list(@RequestBody byte[] body) {
        var request = parse(body, Search.class);
        return ResultBody.success(request, service.list(request.getData()));
    }

    @PostMapping("/bags")
    public ResultBody<List<Bag>> bags(@RequestBody byte[] body) {
        var request = parse(body, BagQuery.class);
        return ResultBody.success(request, service.bags(request.getData()));
    }

    @PostMapping("/create")
    public ResultBody<Created> create(@AuthenticationPrincipal UserDetailsImpl admin, @RequestBody byte[] body) {
        var request = parse(body, Create.class);
        var form = request.getData();
        if (form.count() > 0 && form.count() <= 10000) AdminAssetAudit.target("count", form.count());
        if (form.giftBagId() != null && !"0".equals(form.giftBagId())) {
            AdminAssetAudit.target("bag", id(form.giftBagId()));
        }
        var created = service.create(actor(admin), admin.getUsername(), request.getRequestId(), form);
        AdminAssetAudit.target("batch", id(created.id()));
        return ResultBody.success(request, created);
    }

    @PostMapping("/remove")
    public ResultBody<Boolean> remove(@RequestBody byte[] body) {
        var request = parse(body, Remove.class);
        long batch = id(request.getData().id());
        AdminAssetAudit.target("batch", batch);
        return ResultBody.success(request, service.remove(batch, request.getData().confirmation()));
    }

    @PostMapping("/codes")
    public ResultBody<Page<Code>> codes(@AuthenticationPrincipal UserDetailsImpl admin, @RequestBody byte[] body,
                                       HttpServletResponse response) {
        var request = parse(body, Detail.class);
        var query = request.getData();
        long batch = id(query.id());
        protect(admin, batch, false, response);
        return ResultBody.success(request, service.codes(batch, query.pageNo(), query.pageSize(), false));
    }

    @PostMapping("/export")
    public ResultBody<Page<Code>> export(@AuthenticationPrincipal UserDetailsImpl admin, @RequestBody byte[] body,
                                        HttpServletResponse response) {
        var request = parse(body, Target.class);
        long batch = id(request.getData().id());
        protect(admin, batch, true, response);
        return ResultBody.success(request, service.codes(batch, 1, 0, true));
    }

    private void protect(UserDetailsImpl admin, long batch, boolean export, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store, private");
        AdminAssetAudit.target("batch", batch);
        var permissions = access.permissions(actor(admin));
        if (!permissions.can("game:cdk:list") || !permissions.can("game:cdk:codes")
                || (export && !permissions.can("game:cdk:export"))) throw error("denied");
    }

    private static int actor(UserDetailsImpl admin) {
        if (admin == null || admin.getId() == null || admin.getId() <= 0) throw error("denied");
        return admin.getId();
    }
}
