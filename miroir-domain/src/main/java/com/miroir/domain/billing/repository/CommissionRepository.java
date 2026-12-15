package com.miroir.domain.billing.repository;

public interface CommissionRepository {
    java.util.Optional<com.miroir.domain.billing.model.CommissionAccount> findCommission(
            String orderId);

    void saveCommission(com.miroir.domain.billing.model.CommissionAccount account);
}
