package com.miroir.application.billing.usecase;

import com.miroir.application.shared.*;
import com.miroir.domain.billing.repository.*;

import java.time.Instant;

public class CloseBillingCycleUseCase {

    private final BillingCycleRepository cycles;

    private final SubscriptionRepository subscriptions;

    public CloseBillingCycleUseCase(
            BillingCycleRepository cycles, SubscriptionRepository subscriptions) {
        this.cycles = cycles;
        this.subscriptions = subscriptions;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public void execute(String id, Instant now, ActivateSubscriptionUseCase.CycleClosing invoice) {
        DomainFailures.translate(
                () -> {
                    var cycle = cycles.findCycle(id).orElse(null);
                    if (cycle == null || !cycle.closeIfExpired(now) || !cycles.saveLifecycle(cycle))
                        return null;
                    invoice.invoice(cycle.ownerId(), cycle.id(), now);
                    var root = subscriptions.findSubscription(cycle.ownerId());
                    var pending = subscriptions.pendingRenewal(cycle.ownerId());
                    if (root.isPresent() && pending.isPresent())
                        root.get()
                                .renew(cycle, pending.get(), now)
                                .ifPresent(subscriptions::saveRenewal);
                    return null;
                });
    }
}
