package com.miroir.controller.security;

import jakarta.servlet.http.HttpServletRequest;

import java.util.List;

/** Existing API authentication profiles; public provider and credential endpoints stay public. */
public final class ApiRoutePolicy {
    private ApiRoutePolicy() {}

    private static boolean under(String path, String prefix) {
        return path.equals(prefix) || path.startsWith(prefix + "/");
    }

    public static boolean optionalUser(HttpServletRequest request) {
        return "POST".equals(request.getMethod())
                && request.getRequestURI().equals("/api/stylist/recommend");
    }

    public static AccountRole requiredRole(HttpServletRequest request) {
        if ("OPTIONS".equals(request.getMethod())) return null;
        String path = request.getRequestURI(), method = request.getMethod();
        if (under(path, "/api/admin") || path.equals("/api/admin-auth/me"))
            return AccountRole.ADMIN;
        for (String prefix :
                List.of(
                        "/api/shop-products",
                        "/api/shop-orders",
                        "/api/shop-chat",
                        "/api/shop-notifications",
                        "/api/shops",
                        "/api/shipping-configs"))
            if (under(path, prefix)) return AccountRole.SHOP_OWNER;
        if (List.of(
                                "/api/payments/me",
                                "/api/payments/invoices",
                                "/api/payments/create",
                                "/api/payments/trial")
                        .contains(path)
                || under(path, "/api/payments/quote")) return AccountRole.SHOP_OWNER;
        for (String prefix :
                List.of("/api/users", "/api/orders", "/api/chat", "/api/notifications", "/api/fit"))
            if (under(path, prefix)) return AccountRole.USER;
        if (path.equals("/api/user-auth/me")) return AccountRole.USER;
        if ("POST".equals(method)
                && (List.of("/api/tryon/catalog", "/api/tryon/custom").contains(path)
                        || path.matches("/api/catalog/products/[^/]+/feedback")))
            return AccountRole.USER;
        return null;
    }
}
