package com.miroir.application.billing.usecase;

import com.miroir.domain.billing.repository.*;

import java.time.Instant;
import java.util.Optional;

public class RemindBillingCycleUseCase {

    private final BillingCycleRepository cycles;

    private final SubscriptionRepository subscriptions;

    public RemindBillingCycleUseCase(
            BillingCycleRepository cycles, SubscriptionRepository subscriptions) {
        this.cycles = cycles;
        this.subscriptions = subscriptions;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Optional<String> execute(String id, Instant now) {
        {
            var cycle = cycles.findCycle(id).orElse(null);
            if (cycle == null) return Optional.empty();
            boolean pending =
                    subscriptions
                            .findSubscription(cycle.ownerId())
                            .map(s -> s.state().pendingRenewal())
                            .orElse(false);
            return cycle.remind(now, pending) && cycles.saveLifecycle(cycle)
                    ? Optional.of(cycle.ownerId())
                    : Optional.empty();
        }
    }
}
