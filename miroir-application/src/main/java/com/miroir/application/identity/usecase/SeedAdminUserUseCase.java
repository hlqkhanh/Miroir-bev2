package com.miroir.application.identity.usecase;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.*;
import com.miroir.domain.identity.model.Account;
import com.miroir.domain.identity.repository.AccountRepository;

import java.util.Map;

public class SeedAdminUserUseCase {

    private final AccountRepository accounts;

    private final SecurityPort security;

    public SeedAdminUserUseCase(AccountRepository accounts, SecurityPort security) {
        this.accounts = accounts;
        this.security = security;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Map<String, Object> execute(String email, String password, String name) {
        String normalized = str(email).trim().toLowerCase(java.util.Locale.ROOT);
        return DomainFailures.translate(
                () -> {
                    Account.validateAdminProvisioning(normalized, password);
                    {
                        var now = java.time.Instant.now();
                        var hash = security.hash(password);
                        var display = str(name).isBlank() ? "MIROIR Admin" : name.trim();
                        var existing = accounts.findByEmail("admin", normalized);
                        var account =
                                existing.orElseGet(
                                        () ->
                                                Account.register(
                                                        id(),
                                                        "admin",
                                                        normalized,
                                                        display,
                                                        hash,
                                                        now));
                        if (existing.isPresent()) account.provisionAdmin(display, hash, now);
                        accounts.save(account);
                        var state = account.original();
                        var response =
                                m(
                                        "id",
                                        account.id(),
                                        "email",
                                        normalized,
                                        "name",
                                        display,
                                        "status",
                                        "active",
                                        "updatedAt",
                                        java.util.Date.from(now));
                        if (state.createdAt() != null)
                            response.put("createdAt", java.util.Date.from(state.createdAt()));
                        return response;
                    }
                });
    }
}
