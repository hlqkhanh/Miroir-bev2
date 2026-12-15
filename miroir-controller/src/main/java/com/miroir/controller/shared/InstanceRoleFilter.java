package com.miroir.controller.shared;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public final class InstanceRoleFilter extends OncePerRequestFilter {
    private final Environment environment;

    public InstanceRoleFilter(Environment environment) {
        this.environment = environment;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        response.setHeader("X-Instance-Id", environment.getProperty("INSTANCE_ID", "standalone"));
        String path = request.getRequestURI();
        boolean worker = "worker".equals(environment.getProperty("MIROIR_ROLE", "api"));
        boolean chat = path.matches("/api/(shop-chat|chat)(/.*)?") || path.startsWith("/socket.io");
        if (worker && path.startsWith("/api/")
                || chat && !environment.getProperty("CHAT_ENABLED", Boolean.class, true)) {
            response.setStatus(503);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"success\":false,\"message\":\"This feature is temporarily unavailable.\",\"code\":503,\"result\":null}");
            return;
        }
        chain.doFilter(request, response);
    }
}
