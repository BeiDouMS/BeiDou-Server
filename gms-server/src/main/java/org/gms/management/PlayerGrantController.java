package org.gms.management;

import lombok.RequiredArgsConstructor;
import org.gms.exception.BizException;
import org.gms.management.PlayerGrantService.Receipt;
import org.gms.model.dto.ResultBody;
import org.gms.service.UserDetailsImpl;
import org.gms.util.I18nUtil;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** AdminPolicy 对未列入授权清单的接口要求 root，占位前再验证对应岗位。 */
@RestController
@RequestMapping("/management/v1/grants")
@RequiredArgsConstructor
public class PlayerGrantController {
    private final PlayerGrantService service;

    @GetMapping("/latest")
    public ResultBody<Receipt> latest(@AuthenticationPrincipal UserDetailsImpl admin) {
        return ResultBody.success(service.latest(actor(admin)));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResultBody<Receipt> submit(@AuthenticationPrincipal UserDetailsImpl admin, @RequestBody byte[] body) {
        int id = actor(admin);
        var request = PlayerGrantService.parse(body, PlayerGrantService.Form.class);
        return ResultBody.success(request, service.submit(id, request.getRequestId(), request.getData()));
    }

    @PostMapping(value = "/check", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResultBody<Receipt> check(@AuthenticationPrincipal UserDetailsImpl admin, @RequestBody byte[] body) {
        int id = actor(admin);
        var request = PlayerGrantService.parse(body, PlayerGrantService.Check.class);
        return ResultBody.success(request, service.check(id, request.getData()));
    }

    private static int actor(UserDetailsImpl admin) {
        if (admin == null || admin.getId() == null || admin.getId() <= 0)
            throw new BizException(I18nUtil.getExceptionMessage("adminweb.denied"));
        return admin.getId();
    }
}
