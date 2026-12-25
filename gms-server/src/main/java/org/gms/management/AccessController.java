package org.gms.management;

import lombok.RequiredArgsConstructor;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.SubmitBody;
import org.gms.service.UserDetailsImpl;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/management/v1/access")
@RequiredArgsConstructor
public class AccessController {
    private final AccessService service;

    @GetMapping("/directory")
    public ResultBody<Map<String,Object>> directory() {
        return ResultBody.success(service.directory());
    }

    @PostMapping("/roles")
    public ResultBody<Boolean> roles(@RequestBody SubmitBody<AccessService.RoleForm> request,
                                     @AuthenticationPrincipal UserDetailsImpl user) {
        service.save(request.getData(), user);
        return ResultBody.success(request, true);
    }

    @PostMapping("/assign")
    public ResultBody<Boolean> assign(@RequestBody SubmitBody<AccessService.Assignment> request,
                                      @AuthenticationPrincipal UserDetailsImpl user) {
        service.assign(request.getData(), user);
        return ResultBody.success(request, true);
    }

    @GetMapping("/audit")
    public ResultBody<Map<String,Object>> audit(@RequestParam(name = "actor", defaultValue = "") String actor,
                                                @RequestParam(name = "permission", defaultValue = "") String permission,
                                                @RequestParam(name = "result", defaultValue = "") String result,
                                                @RequestParam(name = "page", defaultValue = "1") int page,
                                                @RequestParam(name = "before", required = false) Long before) {
        return ResultBody.success(service.audit(actor, permission, result, page, before));
    }
}
