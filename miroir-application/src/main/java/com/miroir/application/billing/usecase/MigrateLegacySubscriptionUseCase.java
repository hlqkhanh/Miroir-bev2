package com.miroir.application.billing.usecase;

import com.miroir.domain.billing.repository.LegacySubscriptionRepository;

import java.time.Instant;

public class MigrateLegacySubscriptionUseCase {

    private final LegacySubscriptionRepository subscriptions;

    public MigrateLegacySubscriptionUseCase(LegacySubscriptionRepository subscriptions) {
        this.subscriptions = subscriptions;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public void execute(String ownerId) {
        com.miroir.application.shared.DomainFailures.translate(
                () -> {
                    subscriptions
                            .findLegacy(ownerId)
                            .flatMap(s -> s.migrate(Instant.now()))
                            .ifPresent(subscriptions::saveMigration);
                    return null;
                });
    }
}
