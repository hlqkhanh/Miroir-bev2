package com.miroir.controller.security;

import com.miroir.application.catalog.ProductSupport;
import com.miroir.application.shared.ApiFailure;

import jakarta.servlet.*;
import jakarta.servlet.http.*;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Locale;

public final class BearerAccountAuthenticationFilter extends OncePerRequestFilter {
    private final AuthenticationManager manager;
    private final ApiSecurityErrors errors;
    private final ProductSupport products;

    public BearerAccountAuthenticationFilter(
            AuthenticationManager manager, ApiSecurityErrors errors, ProductSupport products) {
        this.manager = manager;
        this.errors = errors;
        this.products = products;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var role = ApiRoutePolicy.requiredRole(request);
        boolean optional = ApiRoutePolicy.optionalUser(request);
        if (role != null || optional) {
            try {
                var authentication =
                        manager.authenticate(
                                new BearerAccountToken(
                                        request.getHeader("Authorization"),
                                        optional ? AccountRole.USER : role));
                var context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(authentication);
                SecurityContextHolder.setContext(context);
                String content = request.getContentType();
                if (role == AccountRole.SHOP_OWNER
                        && request.getRequestURI().startsWith("/api/shop-products")
                        && content != null
                        && content.toLowerCase(Locale.ROOT).startsWith("multipart/form-data")
                        && (request.getMethod().equals("POST")
                                || request.getMethod().equals("PUT")))
                    products.activeOwner(
                            ((AuthenticatedAccount) authentication.getPrincipal()).id());
            } catch (BearerAccountAuthenticationProvider.Failure exception) {
                if (!optional) {
                    ApiFailure failure = exception.failure();
                    if (failure.status() == 401
                            && request.getRequestURI().startsWith("/api/payments/")) {
                        String header = request.getHeader("Authorization");
                        failure =
                                new ApiFailure(
                                        401,
                                        header == null || !header.startsWith("Bearer ")
                                                ? "Bearer token is required."
                                                : "Invalid or expired token.");
                    }
                    errors.write(request, response, failure);
                    return;
                }
            } catch (ApiFailure failure) {
                errors.write(request, response, failure);
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
