package com.ruoyi.web.controller.tool;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.MessageUtils;
import com.ruoyi.framework.web.service.ToolTicketService;
import com.ruoyi.framework.web.service.ToolTicketService.Tool;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** 仅供持有登录令牌和对应菜单权限的若依前端申请工具票据。 */
@Hidden
@RestController
@RequestMapping("/maple/tools/ticket")
public class ToolTicketController
{
    private final ToolTicketService tickets;

    public ToolTicketController(ToolTicketService tickets)
    {
        this.tickets = tickets;
    }

    @PreAuthorize("@ss.hasPermi('monitor:druid:list')")
    @PostMapping("/druid")
    public AjaxResult druid(HttpServletRequest request, HttpServletResponse response)
    {
        return issue(Tool.DRUID, request, response);
    }

    @PreAuthorize("@ss.hasPermi('tool:swagger:list')")
    @PostMapping("/swagger")
    public AjaxResult swagger(HttpServletRequest request, HttpServletResponse response)
    {
        return issue(Tool.SWAGGER, request, response);
    }

    private AjaxResult issue(Tool tool, HttpServletRequest request, HttpServletResponse response)
    {
        return tickets.issue(tool, request, response) ? AjaxResult.success()
                : AjaxResult.error(403, MessageUtils.message("maple.tools.disabled"));
    }
}
