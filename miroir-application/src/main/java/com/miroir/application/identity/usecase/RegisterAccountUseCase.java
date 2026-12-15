package com.miroir.application.identity.usecase;

import com.miroir.application.shared.*;
import com.miroir.domain.identity.model.Account;
import com.miroir.domain.identity.repository.AccountRepository;

import java.time.Instant;

public class RegisterAccountUseCase {

    private final AccountRepository accounts;

    private final SecurityPort security;

    public RegisterAccountUseCase(AccountRepository accounts, SecurityPort security) {
        this.accounts = accounts;
        this.security = security;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Account execute(String role, String email, String name, String password) {
        return DomainFailures.translate(
                () -> {
                    Account.validateRegistration(role, email, name, password);
                    {
                        ApiFailure.require(
                                accounts.findByEmail(role, email).isEmpty(),
                                409,
                                "Email is already registered.");
                        var root =
                                Account.register(
                                        java.util.UUID.randomUUID().toString(),
                                        role,
                                        email,
                                        name,
                                        security.hash(password),
                                        Instant.now());
                        accounts.save(root);
                        return root;
                    }
                });
    }
}
