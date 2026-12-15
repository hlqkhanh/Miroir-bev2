package com.miroir.application.billing.usecase;

import com.miroir.application.shared.*;
import com.miroir.domain.billing.repository.BillingInvoiceRepository;

import java.time.Instant;

public class MarkInvoicePaidUseCase {

    private final BillingInvoiceRepository invoices;

    public MarkInvoicePaidUseCase(BillingInvoiceRepository invoices) {
        this.invoices = invoices;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public void execute(String id, long orderCode) {
        {
            invoices.findInvoice(id)
                    .ifPresent(
                            i -> {
                                if (i.markPaid(orderCode, Instant.now())) invoices.savePaid(i);
                            });
            return;
        }
    }
}
