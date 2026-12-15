package com.miroir.application.billing.usecase;

import com.miroir.domain.billing.repository.BillingInvoiceRepository;

import java.time.Instant;
import java.util.Optional;

public class MarkInvoiceOverdueUseCase {

    private final BillingInvoiceRepository invoices;

    public MarkInvoiceOverdueUseCase(BillingInvoiceRepository invoices) {
        this.invoices = invoices;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Optional<String> execute(String id, Instant now) {
        {
            var invoice = invoices.findInvoice(id).orElse(null);
            return invoice != null && invoice.markOverdue(now) && invoices.saveOverdue(invoice, now)
                    ? Optional.of(invoice.ownerId())
                    : Optional.empty();
        }
    }
}
