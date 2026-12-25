package org.gms.controller;

import com.mybatisflex.core.paginate.Page;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.gms.constants.api.ApiConstant;
import org.gms.dao.entity.AccountsDO;
import org.gms.model.dto.*;
import org.gms.service.AccountService;
import org.gms.management.AccountAdminService;
import org.gms.management.AccountAdminService.Action;
import org.gms.service.UserDetailsImpl;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.HashMap;
import org.gms.management.AccessService;

@RestController
@RequestMapping("/account")
public class AccountController {
    private final AccountService accountService;
    private final AccountAdminService maintenance;

    private final AccessService access;

    @Autowired
    public AccountController(AccountService accountService, AccountAdminService maintenance, AccessService access) {
        this.access = access;
        this.accountService = accountService;
        this.maintenance = maintenance;
    }

    @Tag(name = "/account/" + ApiConstant.LATEST)
    @Operation(summary = "获取我的信息")
    @GetMapping("/" + ApiConstant.LATEST + "/info")
    public ResultBody<Map<String, Object>> info() {
        var account = accountService.getCurrentUser();
        var policy = access.permissions(account.getId());
        Map<String, Object> info = new HashMap<>();
        info.put("id", account.getId());
        info.put("name", account.getName());
        info.put("nick", account.getNick());
        info.put("language", account.getLanguage());
        info.put("webadmin", account.getWebadmin());
        info.put("roles", policy.roles());
        info.put("permissions", policy.permissions());
        info.put("menus", policy.menus());
        return ResultBody.success(info);
    }

    @Tag(name = "/account/" + ApiConstant.LATEST)
    @Operation(summary = "获取账号列表")
    @GetMapping("/" + ApiConstant.LATEST)
    public ResultBody<Page<AccountsDO>> getAccountList(@RequestParam(name = "page", required = false) Integer page,
                                                       @RequestParam(name = "size", required = false) Integer size,
                                                       @RequestParam(name = "id", required = false) Integer id,
                                                       @RequestParam(name = "name", required = false) String name,
                                                       @RequestParam(name = "lastLoginStart", required = false) String lastLoginStart,
                                                       @RequestParam(name = "lastLoginEnd", required = false) String lastLoginEnd,
                                                       @RequestParam(name = "createdAtStart", required = false) String createdAtStart,
                                                       @RequestParam(name = "createdAtEnd", required = false) String createdAtEnd,
                                                       @AuthenticationPrincipal UserDetailsImpl actor) {
        var result = accountService.getAccountList(page, size, id, name, lastLoginStart, lastLoginEnd, createdAtStart, createdAtEnd);
        boolean root = actor != null && access.permissions(actor.getId()).can(org.gms.management.AdminPermissions.INTERNAL);
        result.getRecords().forEach(account -> {
            if (!root) {
                account.setBirthday(null);
                account.setEmail(null);
            }
            if (account.getTempban() != null && account.getTempban().getTime() > System.currentTimeMillis()) {
                account.setBanned(true);
            }
            account.setPassword(null);
            account.setPic(null);
            account.setPin(null);
            account.setMacs(null);
            account.setHwid(null);
            account.setIp(null);
            account.setSitelogged(null);
        });
        return ResultBody.success(result);
    }

    @Tag(name = "/account/" + ApiConstant.LATEST)
    @Operation(summary = "注册账号")
    @PostMapping("/" + ApiConstant.LATEST)
    public ResultBody<Object> register(@RequestBody SubmitBody<AddAccountDTO> submitBody) {
        maintenance.register(submitBody.getData());
        return ResultBody.success();
    }

    @Tag(name = "/account/" + ApiConstant.LATEST)
    @Operation(summary = "更新账号资料[用户](须校验旧密码,新密码留空则不修改)")
    @PutMapping("/" + ApiConstant.LATEST)
    public ResultBody<Object> updateByUser(@RequestBody SubmitBody<UpdateAccountByUserDTO> submitBody) throws NoSuchAlgorithmException {
        accountService.updateAccountByUser(submitBody.getData());
        return ResultBody.success();
    }

    @Tag(name = "/account/" + ApiConstant.LATEST)
    @Operation(summary = "更新账号资料[GM]")
    @PutMapping("/" + ApiConstant.LATEST + "/{id}")
    public ResultBody<Object> updateByGm(@PathVariable("id") int id,
                                         @RequestBody SubmitBody<UpdateAccountByGmDTO> submitBody,
                                         @AuthenticationPrincipal UserDetailsImpl actor) {
        maintenance.legacy(Action.EDIT, id, null, submitBody.getData(), actor);
        return ResultBody.success();
    }

    @Tag(name = "/account/" + ApiConstant.LATEST)
    @Operation(summary = "删除账号")
    @DeleteMapping("/" + ApiConstant.LATEST + "/{id}")
    public ResultBody<Object> delete(@PathVariable("id") int id, @AuthenticationPrincipal UserDetailsImpl actor) {
        // 旧协议没有账号名确认与版本，拒绝无确认删除，不再触发角色和资产级联清理。
        maintenance.legacy(Action.REMOVE, id, null, null, actor);
        return ResultBody.success();
    }

    @Tag(name = "/account/" + ApiConstant.LATEST)
    @Operation(summary = "重置在线状态")
    @PutMapping("/" + ApiConstant.LATEST + "/{id}/reset/logged")
    public ResultBody<Object> resetLoggedIn(@PathVariable("id") int id, @AuthenticationPrincipal UserDetailsImpl actor) {
        maintenance.legacy(Action.RESET, id, null, null, actor);
        return ResultBody.success();
    }

    @Tag(name = "/account/" + ApiConstant.LATEST)
    @Operation(summary = "封停账号")
    @PutMapping("/" + ApiConstant.LATEST + "/{id}/ban")
    public ResultBody<Object> banAccount(@PathVariable("id") int id,
                                         @RequestBody SubmitBody<Map<String, String>> submitBody,
                                         @AuthenticationPrincipal UserDetailsImpl actor) {
        String reason = submitBody.getData() == null ? null : submitBody.getData().get("reason");
        maintenance.legacy(Action.BAN, id, reason, null, actor);
        return ResultBody.success();
    }

    @Tag(name = "/account/" + ApiConstant.LATEST)
    @Operation(summary = "解封账号")
    @PutMapping("/" + ApiConstant.LATEST + "/{id}/unban")
    public ResultBody<Object> unbanAccount(@PathVariable("id") int id, @AuthenticationPrincipal UserDetailsImpl actor) {
        maintenance.legacy(Action.UNBAN, id, null, null, actor);
        return ResultBody.success();
    }
}
