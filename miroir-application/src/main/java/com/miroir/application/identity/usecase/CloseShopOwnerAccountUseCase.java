package com.miroir.application.identity.usecase;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.*;

import java.util.*;

public class CloseShopOwnerAccountUseCase {

    public CloseShopOwnerAccountUseCase(
            com.miroir.domain.identity.repository.AccountRepository accounts,
            com.miroir.domain.identity.repository.AccountMaintenanceRepository maintenance,
            com.miroir.domain.identity.repository.MediaDeletionRepository mediaJobs,
            SecurityPort security) {
        this.accounts = accounts;
        this.maintenance = maintenance;
        this.mediaJobs = mediaJobs;
        this.security = security;
    }

    private final com.miroir.domain.identity.repository.AccountRepository accounts;

    private final com.miroir.domain.identity.repository.AccountMaintenanceRepository maintenance;

    private final com.miroir.domain.identity.repository.MediaDeletionRepository mediaJobs;

    private final SecurityPort security;

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public java.util.List<String> execute(String email, String password) {
        var owner = accounts.findByEmail("shop", email).orElse(null);
        require(
                owner != null && security.matches(password, owner.original().passwordHash()),
                401,
                "Invalid email or password.");
        var closure = owner.requestDeletion();
        var ids = maintenance.shopsForOwner(owner.id());
        var now = java.time.Instant.now();
        for (var asset : maintenance.catalogMedia(ids))
            mediaJobs.enqueue(
                    com.miroir.domain.identity.model.MediaDeletionJob.pending(id(), asset, now));
        maintenance.removeCatalog(ids);
        for (String shop : ids) maintenance.closeShop(closure.closeShop(shop, now));
        maintenance.removeAccount(closure);
        return ids;
    }
}
