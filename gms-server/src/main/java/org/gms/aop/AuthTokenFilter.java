package org.gms.aop;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.NonNull;
import org.gms.management.AdminSessions;
import org.gms.portal.PortalSessions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

public class AuthTokenFilter extends OncePerRequestFilter {
    @Autowired private AdminSessions admins;
    @Autowired private PortalSessions players;

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ") && header.length() <= 4096) {
            String token = header.substring(7);
            UsernamePasswordAuthenticationToken auth = null;
            if (request.getServletPath().startsWith("/portal/")) {
                Integer id = players.resolve(token);
                if (id != null) auth = new UsernamePasswordAuthenticationToken(id.toString(), null,
                        List.of(new SimpleGrantedAuthority("ROLE_PORTAL")));
            } else {
                var user = admins.resolve(token);
                if (user != null) auth = new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
            }
            if (auth != null) {
                auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(auth);
            }
        }
        chain.doFilter(request, response);
    }
}
