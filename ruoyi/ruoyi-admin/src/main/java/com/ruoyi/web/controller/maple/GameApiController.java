package com.ruoyi.web.controller.maple;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Collections;
import java.util.Set;
import org.apache.hc.client5.http.entity.mime.MultipartEntityBuilder;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import com.ruoyi.system.service.ISysOperLogService;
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

/** 固定游戏管理服务的双重授权入口。只记录受控审计字段，禁止复制凭据或正文。 */
@Hidden
@RestController
public class GameApiController
{
    private static final String PREFIX = "/maple-api";
    private static final String GAME_AUTH = "X-Game-Authorization";
    private static final Pattern BEARER = Pattern.compile("Bearer [A-Za-z0-9._~+/-]+=*");
    private final String origin;
    private final CloseableHttpClient client;

    private static final Set<String> LONG_TASKS = Set.of("/windowCashShop/v1/syncFromClientData",
            "/windowCashShop/v1/syncIcons", "/windowCashShop/v1/seedDefaults", "/windowCashShop/v1/seedMountCatalog", "/skillScheme/v1/initBaseline", "/config/v1/importYml",
            "/windowCashShop/v1/importItems", "/windowCashShop/v1/importTsv", "/windowCashShop/v1/refreshNamesFromWz");
    private final ISysOperLogService audit;
    private final GameSessionGrants grants;
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(GameApiController.class);

    public GameApiController(@Value("${RUOYI_GAME_ORIGIN:http://127.0.0.1:8686}") String origin, ISysOperLogService audit,
                             GameSessionGrants grants)
    {
        this.audit = audit;
        this.grants = grants;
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
        if (!raw.startsWith(prefix + "/"))
        {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        String path = raw.substring(prefix.length());
        var user = SecurityUtils.getLoginUser();
        var permissions = grants.current(user);
        var rule = GameOperations.match(permissions, method, path);
        var log = rule == null ? null : new GameOperationLog(rule);
        try
        {
            if (!GameApiPolicy.allowed(permissions, method, path))
            {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            String query = request.getQueryString();
            URI target = new URI(origin + path + (query == null ? "" : "?" + query));
            if (target.getRawFragment() != null)
            {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return;
            }
            HttpUriRequestBase outbound = new HttpUriRequestBase(method, target);
            if (log != null) outbound.setHeader("X-Maple-Trace", log.trace());
            if (LONG_TASKS.contains(path))
            {
                outbound.setConfig(RequestConfig.custom().setAuthenticationEnabled(false).setProtocolUpgradeEnabled(false)
                        .setConnectionRequestTimeout(Timeout.ofSeconds(2)).setResponseTimeout(Timeout.ofSeconds(600)).build());
            }
            // 仅这两个头允许跨服务。若依凭据、Cookie、转发头和游戏返回的响应头均不复制。
            String language = request.getHeader(HttpHeaders.ACCEPT_LANGUAGE);
            if (language != null)
            {
                outbound.setHeader(HttpHeaders.ACCEPT_LANGUAGE, language);
            }
            String game = request.getHeader(GAME_AUTH);
            if (log != null && game == null)
            {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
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
            if ("/config/v1/importYml".equals(path))
            {
                // Spring already parsed the multipart body. Rebuild one bounded file, never relay other parts.
                if (!(request instanceof MultipartHttpServletRequest upload) || upload.getMultiFileMap().size() != 1
                        || upload.getFiles("file").size() != 1)
                {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    return;
                }
                var file = upload.getFiles("file").get(0);
                if (file.isEmpty() || file.getSize() > 2 * 1024 * 1024)
                {
                    response.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
                    return;
                }
                outbound.setEntity(MultipartEntityBuilder.create()
                        .addBinaryBody("file", file.getBytes(), ContentType.APPLICATION_OCTET_STREAM, "config.yml").build());
            }
            else if ("POST".equals(method) || "PUT".equals(method))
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
                var code = result.getFirstHeader("X-Maple-Result");
                if (log != null && code != null) log.result(code.getValue());
                boolean download = "/config/v1/exportYml".equals(path) && result.getCode() == 200 && code == null
                        && result.getFirstHeader(HttpHeaders.CONTENT_DISPOSITION) != null;
                response.setContentType(download ? MediaType.APPLICATION_OCTET_STREAM_VALUE : MediaType.APPLICATION_JSON_VALUE);
                if (download) log.download();
                if (download) response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=config.yml");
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
        finally
        {
            if (log != null)
            {
                try
                {
                    log.save(audit, request, user.getUsername(), response.getStatus());
                }
                catch (RuntimeException failure)
                {
                    // A completed game operation must not appear retryable on a log-store outage.
                    LOG.error("Game audit persistence failed ref={} userId={} op={} status={}", log.trace(),
                            user.getUserId(), rule.slug() + "/" + rule.action(), response.getStatus());
                }
            }
        }
    }
}
