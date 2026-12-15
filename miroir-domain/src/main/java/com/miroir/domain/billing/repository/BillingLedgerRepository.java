package com.miroir.domain.billing.repository;

public interface BillingLedgerRepository {
    void append(com.miroir.domain.billing.model.LedgerEntry entry);

    java.util.List<com.miroir.domain.billing.model.LedgerEntry> unbilled(
            String owner, java.util.List<String> cycles);
}
