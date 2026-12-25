package org.gms.management;

import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.gms.dao.mapper.ManagementAccessMapper;
import org.gms.model.dto.ResultBody;
import org.gms.service.UserDetailsImpl;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/** Resolve the matched MVC pattern, never a user supplied URL, for permission and audit. */
@RestControllerAdvice
@RequiredArgsConstructor
public class AdminPolicy implements WebMvcConfigurer, HandlerInterceptor, ResponseBodyAdvice<Object> {
    private final AccessService access;
    private final ManagementAccessMapper audit;
    private record Action(String actor, String permission, String operation) {}
    private static final String ACTION = AdminPolicy.class.getName();
    private static final String RESULT = ACTION + ".code";

    @Override public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    static String required(String op) {
        return switch (op) {
            case "GET /account/v1/info", "DELETE /auth/v1/logout", "GET /auth/v1/refreshToken" -> "";
            default -> OperationRegistry.required(op, null);
        };
    }

    static String registeredPattern(String pattern, Object variables) {
        // Some controllers declare the API version as a path variable. Never substitute user IDs.
        if (variables instanceof Map<?, ?> values && "v1".equals(values.get("v"))) {
            return pattern.replace("/{v}/", "/v1/");
        }
        return pattern;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod)) return true;
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        // Spring Security has already restricted player sessions to the portal controllers.
        String pattern = registeredPattern(String.valueOf(request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE)),
                request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE));
        String operation = request.getMethod() + " " + pattern;
        boolean managed = OperationRegistry.contains(operation);
        boolean asset = AdminAssetAudit.applies(pattern) || managed;
        if (authentication == null || !(authentication.getPrincipal() instanceof UserDetailsImpl admin)) {
            if (asset) response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return !asset;
        }
        if (operation.equals("POST /auth/v1/login") || operation.equals("DELETE /auth/v1/logout")) return true;
        var actor = access.permissions(admin.getId());
        String permission = managed ? OperationRegistry.required(operation, actor) : required(operation);
        // Never store query strings, user-entered paths, files or request/response bodies.
        if (managed) {
            String id = request.getHeader("X-Maple-Trace");
            if (id != null && id.matches("[a-f0-9]{32}")) operation += " ref=" + id;
        }
        if (!actor.can(permission)) {
            audit.record(admin.getUsername(), permission, operation, 403);
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return false;
        }
        if (asset) AdminAssetAudit.begin(audit, request, admin.getUsername(), permission, operation);
        if (managed && request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE) instanceof Map<?, ?> vars) {
            for (String field : List.of("id", "accountId", "itemId", "configId", "schemeId", "rewardId")) {
                if (vars.containsKey(field)) AdminAssetAudit.target("id", vars.get(field));
            }
        }
        if (asset || permission.equals(AdminPermissions.INTERNAL) || !request.getMethod().equals("GET")) {
            request.setAttribute(ACTION, new Action(admin.getUsername(), permission, operation));
        }
        return true;
    }

    @Override public boolean supports(MethodParameter type, Class<? extends HttpMessageConverter<?>> converter) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter type, MediaType media,
                                  Class<? extends HttpMessageConverter<?>> converter,
                                  ServerHttpRequest request, ServerHttpResponse response) {
        if (request instanceof ServletServerHttpRequest servlet && body instanceof ResultBody<?> result) {
            servlet.getServletRequest().setAttribute(RESULT, result.getCode());
            if (servlet.getServletRequest().getAttribute(ACTION) != null
                    && servlet.getServletRequest().getHeader("X-Maple-Trace") != null)
                response.getHeaders().set("X-Maple-Result", String.valueOf(result.getCode()));
        }
        return body;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        if (request.getAttribute(ACTION) instanceof Action a) {
            int code = ex != null ? 500 : request.getAttribute(RESULT) instanceof Integer value ? value : response.getStatus();
            if (AdminAssetAudit.finish(audit, request, code)) return;
            audit.record(a.actor(), a.permission(), a.operation(), code);
        }
    }
}
