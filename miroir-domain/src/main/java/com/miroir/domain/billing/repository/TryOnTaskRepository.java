package com.miroir.domain.billing.repository;

public interface TryOnTaskRepository {
    java.util.Optional<com.miroir.domain.billing.model.TryOnBillingTask> findTask(String id);

    void register(com.miroir.domain.billing.model.TryOnRegistration registration);

    void saveSettlement(
            com.miroir.domain.billing.model.TryOnBillingTask task, java.time.Instant now);
}
