package com.miroir.domain.billing.repository;

public interface BillingCycleRepository {
    java.util.Optional<com.miroir.domain.billing.model.BillingCycle> findCycle(String id);

    boolean saveLifecycle(com.miroir.domain.billing.model.BillingCycle cycle);

    void saveUsage(com.miroir.domain.billing.model.BillingCycle cycle);
}
