package com.miroir.domain.billing.repository;

import com.miroir.domain.billing.model.*;
import java.util.Optional;
import java.time.Instant;

public interface SubscriptionRepository {
    Optional<ActivationPayment> activationPayment(String paymentId);

    boolean claimPayment(String paymentId);

    Optional<ShopSubscription> findSubscription(String ownerId);

    Optional<ShopSubscription.PendingRenewal> pendingRenewal(String ownerId);

    void saveRenewal(ShopSubscription.Renewal renewal);

    void saveActivation(ShopSubscription.Activation activation, Instant now);
}
