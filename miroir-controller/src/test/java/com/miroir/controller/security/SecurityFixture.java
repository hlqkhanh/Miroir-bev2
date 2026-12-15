package com.miroir.controller.security;

import com.miroir.application.identity.IdentitySupport;
import com.miroir.application.shared.*;

import java.lang.reflect.Proxy;
import java.util.*;

final class SecurityFixture {

    final Map<String, Map<String, Object>> accounts = new HashMap<>();

    int verifications;

    boolean lastAdmin;

    SecurityFixture() {
        for (var role : AccountRole.values()) {
            var account = new LinkedHashMap<String, Object>();
            account.put("id", role.accountType() + "-id");
            account.put("status", "active");
            account.put("password", "hash-must-not-appear-in-security-logs");
            account.put("nullable", null);
            accounts.put(role.accountType(), account);
        }
    }

    IdentitySupport identity() {
        var queries =
                (com.miroir.application.identity.IdentityQueries)
                        Proxy.newProxyInstance(
                                com.miroir.application.identity.IdentityQueries.class
                                        .getClassLoader(),
                                new Class<?>[] {
                                    com.miroir.application.identity.IdentityQueries.class
                                },
                                (proxy, method, args) -> {
                                    if (!method.getName().equals("account"))
                                        throw new AssertionError(method.getName());
                                    String role = (String) args[0];
                                    var account = accounts.get(role);
                                    if (account == null
                                            || !Objects.equals(account.get("id"), args[1]))
                                        return Optional.empty();
                                    return Optional.of(
                                            new com.miroir.application.identity.model
                                                    .AccountSnapshot(
                                                    String.valueOf(account.get("id")),
                                                    role,
                                                    null,
                                                    null,
                                                    String.valueOf(account.get("status")),
                                                    com.miroir.application.identity.model
                                                            .AccountSnapshot.SubscriptionAccess
                                                            .empty()));
                                });
        SecurityPort security =
                new SecurityPort() {

                    public String hash(String value) {
                        throw new AssertionError();
                    }

                    public boolean matches(String value, String hash) {
                        throw new AssertionError();
                    }

                    public String sign(Map<String, Object> claims, boolean admin) {
                        throw new AssertionError();
                    }

                    public Map<String, Object> verify(String token, boolean admin) {
                        verifications++;
                        lastAdmin = admin;
                        if (token.equals("expired") || token.equals("bad"))
                            throw new ApiFailure(401, "Invalid JWT");
                        String type =
                                token.equals("shop")
                                        ? "shop"
                                        : token.equals("admin") ? "admin" : "user";
                        if (admin != type.equals("admin"))
                            throw new ApiFailure(401, "Wrong signing key");
                        return switch (type) {
                            case "shop" ->
                                    Map.of(
                                            "ownerId", // Existing owner tokens need no role claim.
                                            "shop-id");
                            case "admin" -> Map.of("adminId", "admin-id", "role", "admin");
                            default -> Map.of("userId", "user-id", "role", "user");
                        };
                    }
                };
        return new IdentitySupport(queries, security, null, null, null);
    }
}
