package com.ruoyi.web.controller.maple;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Collections;
import java.util.regex.Pattern;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.InputStreamEntity;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.common.utils.SecurityUtils;
import io.swagger.v3.oas.annotations.Hidden;

/** 固定游戏管理服务的双重授权入口。不要在此记录请求头、请求正文或操作日志。 */
@Hidden
@RestController
public class GameApiController
{
    private static final String PREFIX = "/maple-api";
    private static final String GAME_AUTH = "X-Game-Authorization";
    private static final Pattern BEARER = Pattern.compile("Bearer [A-Za-z0-9._~+/-]+=*");
    private final String origin;
    private final CloseableHttpClient client;

    public GameApiController(@Value("${RUOYI_GAME_ORIGIN:http://127.0.0.1:8686}") String origin)
    {
        this.origin = checkedOrigin(origin);
        var manager = PoolingHttpClientConnectionManagerBuilder.create()
                .setDefaultConnectionConfig(ConnectionConfig.custom().setConnectTimeout(Timeout.ofSeconds(3)).build())
                .setMaxConnPerRoute(24).setMaxConnTotal(24).build();
        client = HttpClients.custom().setConnectionManager(manager)
                .disableAutomaticRetries().disableRedirectHandling().disableCookieManagement()
                .disableConnectionState().disableAuthCaching().disableContentCompression()
                .setDefaultRequestConfig(RequestConfig.custom().setAuthenticationEnabled(false)
                        .setProtocolUpgradeEnabled(false).setConnectionRequestTimeout(Timeout.ofSeconds(2))
                        .setResponseTimeout(Timeout.ofSeconds(12)).build())
                .build();
    }

    private static String checkedOrigin(String value)
    {
        try
        {
            URI uri = new URI(value);
            if (("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getPort() != 0 && uri.getPort() <= 65535
                    && uri.getRawUserInfo() == null && uri.getRawQuery() == null && uri.getRawFragment() == null
                    && ("".equals(uri.getRawPath()) || "/".equals(uri.getRawPath())))
            {
                return uri.getScheme() + "://" + uri.getRawAuthority();
            }
        }
        catch (URISyntaxException ignored)
        {
            // 配置错误不回显原值。
        }
        throw new IllegalArgumentException("Invalid RUOYI_GAME_ORIGIN");
    }

    @PreDestroy
    public void close() throws IOException
    {
        client.close();
    }

    @RequestMapping(PREFIX + "/**")
    public void forward(HttpServletRequest request, HttpServletResponse response)
    {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        String prefix = request.getContextPath() + PREFIX;
        String raw = request.getRequestURI();
        String method = request.getMethod();
        if (!raw.startsWith(prefix + "/") || !GameApiPolicy.allowed(SecurityUtils.getLoginUser().getPermissions(),
                method, raw.substring(prefix.length())))
        {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        String path = raw.substring(prefix.length());
        try
        {
            String query = request.getQueryString();
            URI target = new URI(origin + path + (query == null ? "" : "?" + query));
            if (target.getRawFragment() != null)
            {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return;
            }
            HttpUriRequestBase outbound = new HttpUriRequestBase(method, target);
            // 仅这两个头允许跨服务。若依凭据、Cookie、转发头和游戏返回的响应头均不复制。
            String language = request.getHeader(HttpHeaders.ACCEPT_LANGUAGE);
            if (language != null)
            {
                outbound.setHeader(HttpHeaders.ACCEPT_LANGUAGE, language);
            }
            String game = request.getHeader(GAME_AUTH);
            if (game != null && !"/auth/v1/login".equals(path))
            {
                String outer = request.getHeader(HttpHeaders.AUTHORIZATION);
                if (!BEARER.matcher(game).matches() || Collections.list(request.getHeaders(GAME_AUTH)).size() != 1
                        || game.equals(outer) || game.substring(7).equals(outer))
                {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    return;
                }
                outbound.setHeader(HttpHeaders.AUTHORIZATION, game);
            }
            if ("POST".equals(method))
            {
                String type = request.getContentType();
                if (type == null || !MediaType.APPLICATION_JSON_VALUE.equalsIgnoreCase(type.split(";", 2)[0].trim()))
                {
                    response.setStatus(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE);
                    return;
                }
                outbound.setEntity(new InputStreamEntity(request.getInputStream(), request.getContentLengthLong(),
                        ContentType.APPLICATION_JSON));
            }
            client.execute(outbound, result -> {
                response.setStatus(result.getCode());
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                if (result.getEntity() != null)
                {
                    result.getEntity().getContent().transferTo(response.getOutputStream());
                }
                return null;
            });
        }
        catch (URISyntaxException | IllegalArgumentException ignored)
        {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        }
        catch (IOException ignored)
        {
            // 已发送的操作结果可能未知。禁止重试，也不将下游异常内容暴露给外部。
            if (!response.isCommitted())
            {
                response.resetBuffer();
                response.setStatus(HttpServletResponse.SC_BAD_GATEWAY);
            }
        }
    }
}
