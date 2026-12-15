package com.miroir.application.billing.usecase;

import com.miroir.application.shared.ApiFailure;
import com.miroir.domain.billing.model.ShopSubscription;
import com.miroir.domain.billing.repository.SubscriptionRepository;
import com.miroir.domain.shared.DomainViolation;
import java.time.Instant;

public final class CheckShopTryOnUseCase {
    private final SubscriptionRepository subscriptions;

    public CheckShopTryOnUseCase(SubscriptionRepository subscriptions) {
        this.subscriptions = subscriptions;
    }

    public ShopSubscription execute(String owner, String message) {
        var root =
                subscriptions
                        .findSubscription(owner)
                        .orElseThrow(() -> new ApiFailure(403, message));
        try {
            root.assertTryOn(Instant.now());
        } catch (DomainViolation e) {
            throw new ApiFailure(403, message);
        }
        return root;
    }
}
