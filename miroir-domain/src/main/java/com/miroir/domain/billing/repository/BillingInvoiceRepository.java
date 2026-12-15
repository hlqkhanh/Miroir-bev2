package com.miroir.domain.billing.repository;

public interface BillingInvoiceRepository {
    java.util.Optional<com.miroir.domain.billing.model.BillingInvoice> findInvoice(String id);

    void issue(com.miroir.domain.billing.model.BillingInvoice invoice);

    boolean saveOverdue(
            com.miroir.domain.billing.model.BillingInvoice invoice, java.time.Instant now);

    void savePaid(com.miroir.domain.billing.model.BillingInvoice invoice);
}
