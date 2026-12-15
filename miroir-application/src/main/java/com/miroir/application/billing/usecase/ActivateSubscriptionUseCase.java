package com.miroir.application.billing.usecase;

import com.miroir.application.shared.*;
import com.miroir.domain.billing.repository.SubscriptionRepository;

import java.time.Instant;

public class ActivateSubscriptionUseCase {

    public interface CycleClosing {

        void invoice(String owner, String cycle, Instant now);
    }

    private final SubscriptionRepository subscriptions;

    private final com.miroir.domain.billing.repository.BillingCycleRepository cycles;

    public ActivateSubscriptionUseCase(
            SubscriptionRepository subscriptions,
            com.miroir.domain.billing.repository.BillingCycleRepository cycles) {
        this.subscriptions = subscriptions;
        this.cycles = cycles;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Instant execute(String paymentId, CycleClosing closing) {
        return DomainFailures.translate(
                () -> {
                    if (!subscriptions.claimPayment(paymentId)) return null;
                    var payment =
                            subscriptions
                                    .activationPayment(paymentId)
                                    .orElseThrow(
                                            () -> new ApiFailure(404, "Payment was not found."));
                    var subscription =
                            subscriptions
                                    .findSubscription(payment.ownerId())
                                    .orElseThrow(
                                            () -> new ApiFailure(404, "Shop owner was not found."));
                    var now = Instant.now();
                    var decision = subscription.activate(payment, now);
                    if (!decision.renewal() && decision.previousCycleId() != null) {
                        cycles.findCycle(decision.previousCycleId())
                                .ifPresent(
                                        c -> {
                                            if (c.closeForPlanChange(now)) cycles.saveLifecycle(c);
                                        });
                        closing.invoice(payment.ownerId(), decision.previousCycleId(), now);
                    }
                    subscriptions.saveActivation(decision, now);
                    return decision.expiresAt();
                });
    }
}
