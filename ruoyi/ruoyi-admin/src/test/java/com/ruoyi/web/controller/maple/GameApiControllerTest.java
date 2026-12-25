package com.ruoyi.web.controller.maple;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.filter.RepeatableFilter;
import static org.junit.jupiter.api.Assertions.*;

/** 仅使用本机临时 HTTP 桩和内存身份，不连接实际游戏、数据库或 Redis。 */
class GameApiControllerTest
{
    private static final String OUTER = "Bearer test-outer";
    private static final String GAME = "Bearer test-game";
    private final AtomicInteger calls = new AtomicInteger();
    private HttpServer mock;
    private GameApiController controller;

    private void backend(HttpHandler handler) throws Exception
    {
        mock = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        mock.createContext("/", exchange -> {
            calls.incrementAndGet();
            try (exchange)
            {
                handler.handle(exchange);
            }
        });
        mock.start();
        controller = new GameApiController("http://127.0.0.1:" + mock.getAddress().getPort() + "/");
    }

    @AfterEach
    void close() throws Exception
    {
        SecurityContextHolder.clearContext();
        if (mock != null)
        {
            mock.stop(0);
        }
        if (controller != null)
        {
            controller.close();
        }
    }

    private MockHttpServletRequest request(String method, String path, String permission)
    {
        LoginUser user = new LoginUser();
        user.setPermissions(Set.of(permission));
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
        var request = new MockHttpServletRequest(method, "/admin/maple-api" + path);
        request.setContextPath("/admin");
        request.addHeader("Authorization", OUTER);
        request.addHeader("Cookie", "fake=ignored");
        request.addHeader("X-Forwarded-Host", "ignored.invalid");
        request.addHeader("Accept-Language", "zh-CN,en-US;q=0.8");
        return request;
    }

    private MockHttpServletResponse forward(MockHttpServletRequest request) throws Exception
    {
        var response = new MockHttpServletResponse();
        new RepeatableFilter().doFilter(request, response, (input, output) -> {
            assertSame(request, input);
            controller.forward(request, response);
        });
        return response;
    }

    @ParameterizedTest
    @CsvSource({
        "workplace,GET,/server/v1/online",
        "accounts,GET,/character/v1/account/123",
        "players,POST,/management/v1/grants",
        "players,GET,/management/v1/grants/latest",
        "players,POST,/management/v1/grants/check",
        "players,POST,/common/v1/getEquipmentInfoByItemId",
        "inventory,POST,/management/v1/inventory/equipment",
        "commands,POST,/command/v1/getCommandListFromDB",
        "quests,GET,/partyQuest/v1/getChains",
        "gifts,POST,/management/v1/giftbags/edit",
        "cdk,POST,/management/v1/cdk/export",
        "content,POST,/management/v1/content/publish",
        "products,GET,/management/v1/commerce/products",
        "orders,GET,/management/v1/commerce/orders/abc123/audit",
        "orders,POST,/management/v1/commerce/orders/abc123/review",
        "access,GET,/management/v1/access/directory",
        "access,POST,/management/v1/access/roles",
        "access,POST,/management/v1/access/assign",
        "audit,GET,/management/v1/access/audit"
    })
    void eachMenuOwnsItsOperationsAndSharesSessionRoutes(String menu, String method, String path)
    {
        var mine = Set.of("maple:" + menu + ":open");
        assertTrue(GameApiPolicy.allowed(mine, method, path));
        assertTrue(GameApiPolicy.allowed(Set.of("*:*:*"), method, path));
        assertTrue(GameApiPolicy.allowed(mine, "POST", "/auth/v1/login"));
        assertTrue(GameApiPolicy.allowed(mine, "DELETE", "/auth/v1/logout"));
        assertTrue(GameApiPolicy.allowed(mine, "GET", "/account/v1/info"));
        assertTrue(GameApiPolicy.allowed(mine, "GET", "/auth/v1/refreshToken"));
        var unrelated = Set.of("maple:" + (menu.equals("accounts") ? "players" : "accounts") + ":open");
        assertFalse(GameApiPolicy.allowed(unrelated, method, path));
        assertFalse(GameApiPolicy.allowed(Set.of("maple:unknown:open"), "POST", "/auth/v1/login"));
    }

    @Test
    void noNetworkForWrongPermissionsMethodsOrPaths() throws Exception
    {
        backend(exchange -> exchange.sendResponseHeaders(200, -1));
        assertEquals(403, forward(request("GET", "/management/v1/access/audit", "maple:access:open")).getStatus());
        assertEquals(403, forward(request("POST", "/auth/v1/login", "system:user:list")).getStatus());
        assertEquals(403, forward(request("DELETE", "/account/v1", "*:*:*")).getStatus());
        assertEquals(403, forward(request("GET", "/management/v1/grants", "*:*:*")).getStatus());
        for (String path : List.of("/portal/v1/me", "/auth/v1/login", "/account/v1/", "/account/v1;ignored",
                "//example.invalid/account/v1", "/%61ccount/v1", "/account/../account/v1", "/account%2fv1",
                "/character/v1/account/17%2finfo", "/character/v1/account/1\\..", "/management/v1/commerce/orders/../audit"))
        {
            assertEquals(403, forward(request("GET", path, "*:*:*")).getStatus());
        }
        assertEquals(0, calls.get());
    }

    @Test
    void onlyForwardsGameCredentialsAndPreservesJsonQueryAndStatus() throws Exception
    {
        String query = "name=%E7%8E%A9%E5%AE%B6&x=a%2Fb&x=a+b&empty=";
        byte[] body = "{\r\n  \"data\": \"原样转发\"\n}".getBytes(StandardCharsets.UTF_8);
        byte[] result = "{\"code\":403}".getBytes(StandardCharsets.UTF_8);
        var matched = new AtomicReference<>(false);
        backend(exchange -> {
            var headers = exchange.getRequestHeaders();
            matched.set("POST".equals(exchange.getRequestMethod())
                    && ("/management/v1/grants?" + query).equals(exchange.getRequestURI().toASCIIString())
                    && List.of(GAME).equals(headers.get("Authorization"))
                    && !headers.containsKey("Cookie") && !headers.containsKey("X-Game-Authorization")
                    && !headers.containsKey("X-Forwarded-Host")
                    && "zh-CN,en-US;q=0.8".equals(headers.getFirst("Accept-Language"))
                    && Arrays.equals(body, exchange.getRequestBody().readAllBytes()));
            exchange.getResponseHeaders().add("Set-Cookie", "ignored=test");
            exchange.getResponseHeaders().add("Authorization", "ignored");
            exchange.sendResponseHeaders(403, result.length);
            exchange.getResponseBody().write(result);
        });
        var req = request("POST", "/management/v1/grants", "maple:players:open");
        req.addHeader("X-Game-Authorization", GAME);
        req.setContentType("application/json;charset=UTF-8");
        req.setQueryString(query);
        req.setContent(body);
        var reply = forward(req);
        assertTrue(matched.get());
        assertEquals(403, reply.getStatus());
        assertArrayEquals(result, reply.getContentAsByteArray());
        assertEquals("no-store", reply.getHeader("Cache-Control"));
        assertNull(reply.getHeader("Set-Cookie"));
        assertNull(reply.getHeader("Authorization"));
        assertEquals(1, calls.get());
    }

    @Test
    void noImplicitIdentityAndNoRedirectOrCookieSharing() throws Exception
    {
        var unsafe = new AtomicInteger();
        backend(exchange -> {
            var headers = exchange.getRequestHeaders();
            if (headers.containsKey("Authorization") || headers.containsKey("Cookie"))
            {
                unsafe.incrementAndGet();
            }
            exchange.getRequestBody().readAllBytes();
            exchange.getResponseHeaders().add("Location", "/other");
            exchange.getResponseHeaders().add("Set-Cookie", "ignored=test; Path=/");
            exchange.sendResponseHeaders(calls.get() == 1 ? 307 : 401, -1);
        });
        var req = request("POST", "/auth/v1/login", "maple:gifts:open");
        req.addHeader("X-Game-Authorization", GAME);
        req.setContentType("application/json");
        req.setContent("{}".getBytes(StandardCharsets.UTF_8));
        var reply = forward(req);
        assertEquals(307, reply.getStatus());
        assertNull(reply.getHeader("Location"));
        assertEquals(1, calls.get());
        assertEquals(401, forward(request("GET", "/account/v1/info", "maple:gifts:open")).getStatus());
        assertEquals(2, calls.get());
        assertEquals(0, unsafe.get());
    }

    @Test
    void noRetryAfterUnavailableOrLostResponse() throws Exception
    {
        backend(exchange -> {
            if (calls.get() == 1)
            {
                exchange.getResponseHeaders().add("Retry-After", "0");
                exchange.sendResponseHeaders(503, -1);
            }
        });
        assertEquals(503, forward(request("GET", "/account/v1", "*:*:*")).getStatus());
        assertEquals(1, calls.get());
        assertEquals(502, forward(request("GET", "/account/v1", "*:*:*")).getStatus());
        assertEquals(2, calls.get());
    }

    @Test
    void refusesMixedOrAmbiguousCredentialsAndInvalidRequests() throws Exception
    {
        backend(exchange -> exchange.sendResponseHeaders(200, -1));
        for (String invalid : List.of(OUTER, "Basic test", "Bearer x, y"))
        {
            var req = request("GET", "/account/v1/info", "*:*:*");
            req.addHeader("X-Game-Authorization", invalid);
            assertEquals(400, forward(req).getStatus());
        }
        var duplicate = request("GET", "/account/v1/info", "*:*:*");
        duplicate.addHeader("X-Game-Authorization", GAME);
        duplicate.addHeader("X-Game-Authorization", GAME);
        assertEquals(400, forward(duplicate).getStatus());
        var fragment = request("GET", "/account/v1", "*:*:*");
        fragment.setQueryString("x=1#ignored");
        assertEquals(400, forward(fragment).getStatus());
        assertEquals(415, forward(request("POST", "/account/v1", "*:*:*")).getStatus());
        assertEquals(0, calls.get());
    }

    @Test
    void requiresFixedHttpOriginWithoutCredentialsPathOrQuery()
    {
        for (String invalid : List.of("file:///tmp", "//example.invalid", "http://bad host", "http://user@host",
                "http://host/path", "http://host?query", "http://host#fragment", "http://host:65536"))
        {
            assertThrows(IllegalArgumentException.class, () -> new GameApiController(invalid));
        }
    }
}
