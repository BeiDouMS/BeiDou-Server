package com.ruoyi.web.controller.maple;

import com.ruoyi.system.domain.SysOperLog;
import com.ruoyi.system.service.impl.SysOperLogServiceImpl;
import com.ruoyi.common.core.domain.entity.SysUser;
import java.util.ArrayList;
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
    private final List<SysOperLog> log = new ArrayList<>();
    private final SysOperLogServiceImpl audit = new SysOperLogServiceImpl()
    {
        @Override public void insertOperlog(SysOperLog record) { log.add(record); }
    };
    private boolean revoked;
    private final GameSessionGrants live = new GameSessionGrants(null, null) {
        @Override Set<String> current(LoginUser session) { return revoked ? Set.of() : session.getPermissions(); }
    };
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
        controller = new GameApiController("http://127.0.0.1:" + mock.getAddress().getPort() + "/", audit, live);
    }

    @Test
    void requiresMenuAndMatchingButtonForEveryMigratedContract() throws Exception
    {
        try (var stream = getClass().getResourceAsStream("/maple/operations.tsv"))
        {
            assertNotNull(stream);
            var slugs = new java.util.HashSet<String>();
            for (String row : new String(stream.readAllBytes(), StandardCharsets.UTF_8).lines().toList())
            {
                String[] fields = row.split("\t");
                String base = "maple:" + fields[0] + ":";
                String path = fields[3].replace("{category}", "mob").replaceAll("[{][A-Za-z]+[}]", "17");
                var menu = Set.of(base + "open");
                slugs.add(fields[0]);
                assertTrue(GameApiPolicy.allowed(menu, "POST", "/auth/v1/login"), path);
                assertEquals("list".equals(fields[1]), GameApiPolicy.allowed(menu, fields[2], path), path);
                assertTrue(GameApiPolicy.allowed(Set.of(base + "open", base + fields[1]), fields[2], path), path);
                assertFalse(GameApiPolicy.allowed(Set.of(base + fields[1]), fields[2], path), path);
                assertFalse(GameApiPolicy.allowed(Set.of("maple:unrelated:open"), fields[2], path), path);
                assertFalse(GameApiPolicy.allowed(Set.of("*:*:*"), fields[2], path + "/x"), path);
            }
            assertEquals(27, slugs.size());
        }
    }

    @Test
    void firstThirteenPagesRequireLiveButtonGrantsAndRecordBothResults() throws Exception
    {
        var seen = new java.util.HashSet<String>();
        var buttons = new java.util.HashSet<String>();
        try (var stream = getClass().getResourceAsStream("/maple/native-actions.tsv"))
        {
            assertNotNull(stream);
            for (String row : new String(stream.readAllBytes(), StandardCharsets.UTF_8).lines().toList())
            {
                String[] fields = row.split("\t");
                String base = "maple:" + fields[0] + ":";
                String method = fields[2];
                String path = fields[3].replaceAll("[{][A-Za-z]+[}]", "17");
                var mine = new java.util.HashSet<>(Set.of(base + "open"));
                seen.add(fields[0]);
                assertEquals(fields[1].equals("list"), GameApiPolicy.allowed(mine, method, path), path);
                assertFalse(GameApiPolicy.allowed(Set.of(base + fields[1]), method, path), path);
                if (!fields[1].equals("list")) buttons.add(base + fields[1]);
                mine.add(base + fields[1]);
                if (fields[1].equals("export") || fields[1].equals("retry"))
                {
                    assertFalse(GameApiPolicy.allowed(mine, method, path), path);
                    mine.add(base + (fields[1].equals("export") ? "codes" : "artisan"));
                }
                if ("products".equals(fields[0]) && "publish".equals(fields[1]))
                {
                    assertFalse(GameApiPolicy.allowed(mine, method, path), path);
                    mine.add(base + "edit");
                }
                assertTrue(GameApiPolicy.allowed(mine, method, path), path);
                assertFalse(GameApiPolicy.allowed(Set.of("*:*:*"), method, path + "/x"), path);
            }
        }
        assertEquals(13, seen.size());
        assertEquals(37, buttons.size());
        for (String old : List.of("stopServer", "startServer", "shutdown", "restartServer"))
            assertFalse(GameApiPolicy.allowed(Set.of("*:*:*"), "GET", "/server/v1/" + old));
        var trace = new AtomicReference<String>();
        backend(exchange -> {
            trace.set(exchange.getRequestHeaders().getFirst("X-Maple-Trace"));
            exchange.getResponseHeaders().add("X-Maple-Result", "20000");
            exchange.sendResponseHeaders(200, -1);
        });
        String op = "/management/v1/accounts/reset";
        assertEquals(403, forward(request("POST", op, "maple:accounts:open")).getStatus());
        assertEquals(0, calls.get());
        assertEquals(1, log.get(0).getStatus());
        var send = request("POST", op, "*:*:*");
        send.addHeader("X-Game-Authorization", GAME);
        send.setContentType("application/json");
        send.setContent("{\"sensitive\":true}".getBytes(StandardCharsets.UTF_8));
        assertEquals(200, forward(send).getStatus());
        assertEquals(0, log.get(1).getStatus());
        assertEquals("maple:accounts:reset", log.get(1).getMethod());
        assertEquals("ref=" + trace.get(), log.get(1).getOperParam());
    }

    @Test
    void putAndDenialRecordOnlyAttributableMetadata() throws Exception
    {
        var body = new AtomicReference<String>();
        var trace = new AtomicReference<String>();
        backend(exchange -> {
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            trace.set(exchange.getRequestHeaders().getFirst("X-Maple-Trace"));
            exchange.getResponseHeaders().add("X-Maple-Result", "40009");
            exchange.sendResponseHeaders(200, -1);
        });
        var denied = request("PUT", "/shop/v1/addShopItem", "maple:npcshop:open");
        assertEquals(403, forward(denied).getStatus());
        assertEquals(0, calls.get());
        assertEquals(1, log.get(0).getStatus());
        var allowed = request("PUT", "/shop/v1/addShopItem", "*:*:*");
        allowed.addHeader("X-Game-Authorization", GAME);
        allowed.setContentType("application/json");
        allowed.setContent("{\"secret\":\"sample\"}".getBytes(StandardCharsets.UTF_8));
        assertEquals(200, forward(allowed).getStatus());
        assertTrue(body.get().contains("sample"));
        assertEquals(1, log.get(1).getStatus());
        assertEquals("test-operator", log.get(1).getOperName());
        assertEquals("ref=" + trace.get(), log.get(1).getOperParam());
        assertTrue(log.get(1).getJsonResult().endsWith("40009"));
    }

    @Test
    void revokedStaffAndMissingGameTokenNeverReachGame() throws Exception
    {
        backend(exchange -> exchange.sendResponseHeaders(200, -1));
        var req = request("GET", "/weather/v1/state", "maple:weather:open");
        assertEquals(403, forward(req).getStatus());
        req.addHeader("X-Game-Authorization", GAME);
        revoked = true;
        assertEquals(403, forward(req).getStatus());
        assertEquals(0, calls.get());
        assertEquals(2, log.size());
        assertEquals(1, log.get(1).getStatus());
    }

    @Test
    void configurationUploadIsRebuiltAndExportRequiresAttachmentForAuditSuccess() throws Exception
    {
        var uploaded = new AtomicReference<String>();
        backend(exchange -> {
            if ("POST".equals(exchange.getRequestMethod()))
            {
                uploaded.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                exchange.getResponseHeaders().add("X-Maple-Result", "20000");
            }
            else if (calls.get() == 2) exchange.getResponseHeaders().add("Content-Disposition", "attachment");
            exchange.sendResponseHeaders(200, -1);
        });
        request("POST", "/config/v1/importYml", "*:*:*");
        var req = new org.springframework.mock.web.MockMultipartHttpServletRequest();
        req.setMethod("POST");
        req.setRequestURI("/maple-api/config/v1/importYml");
        req.addHeader("X-Game-Authorization", GAME);
        req.addFile(new org.springframework.mock.web.MockMultipartFile("file", "private.yml", "text/plain",
                "gms: {}".getBytes(StandardCharsets.UTF_8)));
        assertEquals(200, forward(req).getStatus());
        assertTrue(uploaded.get().contains("gms: {}"));
        assertFalse(uploaded.get().contains("private.yml"));
        assertEquals(0, log.get(0).getStatus());
        var download = request("GET", "/config/v1/exportYml", "*:*:*");
        download.addHeader("X-Game-Authorization", GAME);
        assertEquals("attachment; filename=config.yml", forward(download).getHeader("Content-Disposition"));
        assertEquals(0, log.get(1).getStatus());
        assertNull(forward(download).getHeader("Content-Disposition"));
        assertEquals(1, log.get(2).getStatus());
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
        var operator = new SysUser();
        operator.setUserName("test-operator");
        user.setUser(operator);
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
        var lookup = path.startsWith("/common/") && "players".equals(menu)
                ? Set.of("maple:players:open", "maple:players:grant") : mine;
        var rule = GameOperations.match(lookup, method, path);
        assertNotNull(rule);
        assertEquals(menu, rule.slug());
        assertEquals("list".equals(rule.action()), GameApiPolicy.allowed(mine, method, path));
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
        var req = request("POST", "/management/v1/grants", "*:*:*");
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
        var first = request("GET", "/account/v1", "*:*:*");
        first.addHeader("X-Game-Authorization", GAME);
        assertEquals(503, forward(first).getStatus());
        assertEquals(1, calls.get());
        var second = request("GET", "/account/v1", "*:*:*");
        second.addHeader("X-Game-Authorization", GAME);
        assertEquals(502, forward(second).getStatus());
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
        var unsupported = request("POST", "/account/v1", "*:*:*");
        unsupported.addHeader("X-Game-Authorization", GAME);
        assertEquals(415, forward(unsupported).getStatus());
        assertEquals(0, calls.get());
    }

    @Test
    void requiresFixedHttpOriginWithoutCredentialsPathOrQuery()
    {
        for (String invalid : List.of("file:///tmp", "//example.invalid", "http://bad host", "http://user@host",
                "http://host/path", "http://host?query", "http://host#fragment", "http://host:65536"))
        {
            assertThrows(IllegalArgumentException.class, () -> new GameApiController(invalid, audit, live));
        }
    }
}
