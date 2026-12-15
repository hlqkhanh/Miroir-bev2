package com.miroir.application.identity;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.identity.command.*;
import com.miroir.application.identity.model.*;
import com.miroir.application.identity.usecase.*;
import com.miroir.application.shared.*;
import com.miroir.domain.identity.repository.AccountRepository;

import java.util.*;

public final class IdentitySupport {
    private final IdentityQueries queries;
    private final SecurityPort security;
    private final AccountRepository accounts;
    private final RegisterAccountUseCase registerAccount;
    private final UpdateAccountProfileUseCase updateProfile;

    public IdentitySupport(
            IdentityQueries queries,
            SecurityPort security,
            AccountRepository accounts,
            RegisterAccountUseCase registerAccount,
            UpdateAccountProfileUseCase updateProfile) {
        this.queries = queries;
        this.security = security;
        this.accounts = accounts;
        this.registerAccount = registerAccount;
        this.updateProfile = updateProfile;
    }

    public Map<String, Object> publicAccount(String id, String role) {
        return queries.publicAccount(role, id);
    }

    public Map<String, Object> login(LoginCommand command, String role) {
        String email = str(command.email()).trim().toLowerCase(Locale.ROOT),
                password = str(command.password());
        var account = new LoginAccountUseCase(accounts, security).execute(role, email, password);
        var claims = m("email", email);
        claims.put(
                switch (role) {
                    case "shop" -> "ownerId";
                    case "admin" -> "adminId";
                    default -> "userId";
                },
                account.id());
        if (!"shop".equals(role)) claims.put("role", role);
        return m(
                "success",
                true,
                "shop".equals(role) ? "owner" : "admin".equals(role) ? "admin" : "user",
                queries.publicAccount(role, account.id()),
                "token",
                security.sign(claims, "admin".equals(role)));
    }

    public Map<String, Object> register(RegistrationCommand command, String role) {
        String email = str(command.email()).trim().toLowerCase(Locale.ROOT),
                name = str(command.name()).trim(),
                password = str(command.password());
        var account = registerAccount.execute(role, email, name, password);
        var view = queries.publicAccount(role, account.id());
        if ("shop".equals(role))
            return m(
                    "success",
                    true,
                    "owner",
                    view,
                    "message",
                    "Your shop owner account is pending admin approval.");
        return m(
                "success",
                true,
                "user",
                view,
                "token",
                security.sign(m("userId", account.id(), "email", email, "role", "user"), false));
    }

    public AccountSnapshot authenticate(String authorization, String role, boolean optional) {
        try {
            String[] bearer = authorization == null ? new String[0] : authorization.split(" ", -1);
            require(
                    bearer.length >= 2 && "Bearer".equals(bearer[0]) && !bearer[1].isEmpty(),
                    401,
                    "shop".equals(role)
                            ? "Bearer token is required."
                            : "admin".equals(role)
                                    ? "Admin bearer token is required."
                                    : "User bearer token is required.");
            Map<String, Object> claims;
            try {
                claims = security.verify(bearer[1], "admin".equals(role));
            } catch (ApiFailure failure) {
                if (failure.status() != 401) throw failure;
                throw new ApiFailure(
                        401,
                        "shop".equals(role)
                                ? "Invalid or expired token."
                                : "admin".equals(role)
                                        ? "Invalid or expired admin token."
                                        : "Invalid or expired user token.");
            }
            String key =
                    switch (role) {
                        case "shop" -> "ownerId";
                        case "admin" -> "adminId";
                        default -> "userId";
                    };
            if (!"shop".equals(role))
                require(
                        !text(claims, key).isBlank() && role.equals(claims.get("role")),
                        401,
                        "admin".equals(role) ? "Invalid admin token." : "Invalid user token.");
            // Account IDs in the persisted API contract are strings; do not coerce a signed claim
            // into another ID.
            var account =
                    claims.get(key) instanceof String id
                            ? queries.account(role, id).orElse(null)
                            : null;
            require(
                    account != null && "active".equals(account.status()),
                    401,
                    "shop".equals(role)
                            ? "Shop owner account is not active."
                            : "admin".equals(role)
                                    ? "Admin account is not active."
                                    : "User account is not active.");
            return account;
        } catch (ApiFailure failure) {
            if (optional) return null;
            throw failure;
        }
    }

    public Map<String, Object> profile(String userId, ProfileCommand command, boolean skip) {
        var now = java.time.Instant.now();
        var changes = skip ? null : ProfileChanges.normalize(command, now);
        updateProfile.execute(userId, skip, changes, now);
        return m("success", true, "user", queries.publicAccount("user", userId));
    }

    public String ownerShopId(String ownerId) {
        return queries.shopForOwner(ownerId)
                .orElseThrow(() -> new ApiFailure(404, "Shop was not found."))
                .id();
    }

    public Optional<String> findOwnerShopId(String ownerId) {
        return queries.shopForOwner(ownerId).map(IdentityQueries.ShopRef::id);
    }

    public Map<String, Object> ownerShop(String ownerId) {
        var shop = queries.ownerShopPresentation(ownerId);
        require(shop != null, 404, "Shop was not found.");
        return shop;
    }
}
