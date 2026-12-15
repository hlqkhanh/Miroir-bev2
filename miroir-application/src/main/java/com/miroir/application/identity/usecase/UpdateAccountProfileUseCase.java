package com.miroir.application.identity.usecase;

import com.miroir.application.identity.AccountProfilePort;
import com.miroir.application.shared.*;
import com.miroir.domain.identity.repository.AccountRepository;

import java.time.Instant;

public class UpdateAccountProfileUseCase {

    private final AccountRepository accounts;

    private final AccountProfilePort profiles;

    public UpdateAccountProfileUseCase(AccountRepository accounts, AccountProfilePort profiles) {
        this.accounts = accounts;
        this.profiles = profiles;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public void execute(
            String userId,
            boolean skip,
            com.miroir.application.identity.model.ProfileChanges profile,
            Instant now) {
        DomainFailures.translate(
                () -> {
                    var account =
                            accounts.findById("user", userId)
                                    .orElseThrow(
                                            () ->
                                                    new ApiFailure(
                                                            401, "User account is not active."));
                    account.completeProfile(skip, now);
                    accounts.save(account);
                    if (!skip) profiles.applyChanges(userId, profile);
                    return null;
                });
    }
}
