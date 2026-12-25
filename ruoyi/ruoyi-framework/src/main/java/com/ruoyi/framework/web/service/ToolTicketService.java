package com.ruoyi.framework.web.service;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;
import com.ruoyi.common.constant.CacheConstants;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.core.redis.RedisCache;
import com.ruoyi.common.utils.SecurityUtils;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 内嵌工具不接收 URL 中的登录令牌。短票据只指向当前若依会话，且只能读取指定工具。
 */
@Service
public class ToolTicketService
{
    public enum Tool
    {
        DRUID("monitor:druid:list", "druid", List.of("/druid")),
        SWAGGER("tool:swagger:list", "swagger", List.of("/swagger-ui", "/swagger-ui.html",
                "/v3/api-docs", "/v3/api-docs.yaml", "/webjars/swagger-ui"));

        private final String permission;
        private final String cookie;
        private final List<String> paths;

        Tool(String permission, String scope, List<String> paths)
        {
            this.permission = permission;
            this.cookie = "ry083_" + scope;
            this.paths = paths;
        }
    }

    private static final int LIFETIME_SECONDS = 300;
    private static final Pattern TICKET = Pattern.compile("[A-Za-z0-9_-]{43}");
    // Druid 1.2.x 的首页与详情页也用 POST 读取统计，排除重置、日志导出和内置登录。
    private static final Pattern DRUID_STATS = Pattern.compile("/druid/(?:basic|webapp|"
            + "(?:weburi|websession|sql|wall|datasource|connectionInfo|activeConnectionStackTrace|spring)"
            + "(?:-.+)?)[.]json");
    private final SecureRandom random = new SecureRandom();
    private final RedisCache redis;
    private final boolean druid;
    private final boolean swagger;
    private final String proxyPrefix;

    public ToolTicketService(RedisCache redis,
            @Value("${spring.datasource.druid.statViewServlet.enabled:false}") boolean druid,
            @Value("${springdoc.api-docs.enabled:false}") boolean swagger,
            @Value("${maple.tools.proxy-prefix:/dev-api}") String proxyPrefix)
    {
        this.redis = redis;
        this.druid = druid;
        this.swagger = swagger;
        if (!proxyPrefix.matches("(?:/[a-zA-Z0-9_-]+)*"))
        {
            throw new IllegalArgumentException("maple.tools.proxy-prefix");
        }
        this.proxyPrefix = proxyPrefix;
    }

    private boolean enabled(Tool tool)
    {
        return tool == Tool.DRUID ? druid : swagger;
    }

    private boolean permitted(Tool tool, LoginUser user)
    {
        return user != null && user.getPermissions() != null
                && SecurityUtils.hasPermi(user.getPermissions(), tool.permission);
    }

    private String key(Tool tool, String token)
    {
        return "maple:tools:" + tool.cookie + ":" + token;
    }

    public boolean issue(Tool tool, HttpServletRequest request, HttpServletResponse response)
    {
        LoginUser user = SecurityUtils.getLoginUser();
        if (!enabled(tool) || !permitted(tool, user))
        {
            return false;
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        redis.setCacheObject(key(tool, token), user.getToken(), LIFETIME_SECONDS, TimeUnit.SECONDS);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        // 同一部署可同时代理 /dev-api/swagger-ui 和绝对路径 /v3/api-docs。
        for (String path : tool.paths)
        {
            addCookie(response, tool, token, request.getContextPath() + path, request.isSecure());
            if (!proxyPrefix.isEmpty() && !proxyPrefix.equals(request.getContextPath()))
            {
                addCookie(response, tool, token, proxyPrefix + path, request.isSecure());
            }
        }
        return true;
    }

    private void addCookie(HttpServletResponse response, Tool tool, String token, String path, boolean secure)
    {
        ResponseCookie cookie = ResponseCookie.from(tool.cookie, token).path(path)
                .httpOnly(true).secure(secure).sameSite("Strict").maxAge(LIFETIME_SECONDS).build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    /** 仅在工具路径调用。每次检查原登录是否仍然有效，票据不为管理会话续期。 */
    public boolean allowed(Tool tool, HttpServletRequest request)
    {
        if (!enabled(tool))
        {
            return false;
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        boolean read = "GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod());
        if (tool == Tool.DRUID && path.endsWith(".json"))
        {
            if ((!read && !"POST".equals(request.getMethod())) || !DRUID_STATS.matcher(path).matches())
            {
                return false;
            }
        }
        else if (!read)
        {
            return false;
        }
        Cookie[] cookies = request.getCookies();
        if (cookies == null)
        {
            return false;
        }
        for (Cookie cookie : cookies)
        {
            if (tool.cookie.equals(cookie.getName()) && TICKET.matcher(cookie.getValue()).matches())
            {
                String session = redis.getCacheObject(key(tool, cookie.getValue()));
                if (session != null)
                {
                    LoginUser user = redis.getCacheObject(CacheConstants.LOGIN_TOKEN_KEY + session);
                    return permitted(tool, user) && session.equals(user.getToken());
                }
            }
        }
        return false;
    }
}
