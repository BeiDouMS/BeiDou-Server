package org.gms.aop;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.gms.service.AccountService;
import org.gms.util.RateLimitUtil;
import org.springframework.stereotype.Component;

import java.io.IOException;

/** Spring Security 后的来源封禁及限流。请求流仅由控制器读取一次。 */
@Slf4j
@Component
@AllArgsConstructor
public class ServerFilter extends HttpFilter {
    private final AccountService accountService;

    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        try {
            // 仅信任容器解析的来源，不把地址、转发头或底层异常内容写入日志。
            String remote = request.getRemoteAddr();
            if (remote == null || remote.isBlank() || accountService.isBanned(remote)) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            if (!RateLimitUtil.getInstance().check(remote)) {
                response.setStatus(429);
                return;
            }
        } catch (RuntimeException error) {
            log.error("Web request filter failed: {}", error.getClass().getName());
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return;
        }
        chain.doFilter(request, response);
    }
}
