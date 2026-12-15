package com.miroir.application.identity.usecase;

import com.miroir.application.shared.*;
import com.miroir.domain.identity.model.Account;
import com.miroir.domain.identity.repository.AccountRepository;

import java.time.Instant;

public class ChangeOwnerAccountStatusUseCase {

    private final AccountRepository accounts;

    public ChangeOwnerAccountStatusUseCase(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Account execute(String id, String status) {
        return DomainFailures.translate(
                () -> {
                    Account.validateOwnerStatus(status);
                    {
                        var root =
                                accounts.findById("shop", id)
                                        .orElseThrow(
                                                () ->
                                                        new ApiFailure(
                                                                404, "Shop owner was not found."));
                        root.changeOwnerStatus(status, Instant.now());
                        accounts.save(root);
                        return root;
                    }
                });
    }
}
