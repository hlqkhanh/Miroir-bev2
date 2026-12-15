package com.miroir.application.identity.usecase;

import com.miroir.domain.identity.model.Account;
import com.miroir.domain.identity.repository.AccountRepository;
import com.miroir.application.shared.*;

public final class LoginAccountUseCase {
    private final AccountRepository accounts;
    private final SecurityPort security;

    public LoginAccountUseCase(AccountRepository accounts, SecurityPort security) {
        this.accounts = accounts;
        this.security = security;
    }

    public Account execute(String role, String email, String password) {
        return DomainFailures.translate(
                () -> {
                    ApiFailure.require(
                            !email.isBlank() && !password.isBlank(),
                            400,
                            "email and password are required.");
                    var root = accounts.findByEmail(role, email).orElse(null);
                    ApiFailure.require(
                            root != null
                                    && security.matches(password, root.original().passwordHash()),
                            401,
                            "Invalid email or password.");
                    root.requireLoginActive();
                    return root;
                });
    }
}
