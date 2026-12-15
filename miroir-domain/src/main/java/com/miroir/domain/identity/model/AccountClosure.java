package com.miroir.domain.identity.model;

import static com.miroir.domain.shared.DomainViolation.*;
import java.time.Instant;
import java.util.List;

public record AccountClosure(String accountId, String role, String email) {
    public record ClosedShop(
            String id, String ownerId, String slug, String name, String status, Instant closedAt) {}

    public static void validateOwnerRequest(String email, String password, String confirmation) {
        require(
                !email.isEmpty() && !password.isEmpty() && password.length() <= 1024,
                Kind.INVALID_INPUT,
                "Email and current password are required.");
        require(
                "DELETE".equals(confirmation),
                Kind.INVALID_INPUT,
                "Type DELETE to confirm permanent account deletion.");
    }

    public AccountClosure {
        require(
                List.of("user", "shop").contains(role),
                Kind.INVALID_INPUT,
                "This account cannot be removed through customer or shop deletion.");
    }

    public ClosedShop closeShop(String shopId, Instant now) {
        require("shop".equals(role), Kind.INVALID_INPUT, "A customer account cannot close a shop.");
        return new ClosedShop(
                shopId, accountId, "closed-" + shopId, "Closed boutique", "inactive", now);
    }
}
