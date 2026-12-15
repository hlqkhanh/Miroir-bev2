package com.miroir.domain.billing.repository;

import com.miroir.domain.billing.model.LegacySubscription;
import java.util.Optional;

public interface LegacySubscriptionRepository {
    Optional<LegacySubscription> findLegacy(String ownerId);

    void saveMigration(LegacySubscription.Migration migration);
}
