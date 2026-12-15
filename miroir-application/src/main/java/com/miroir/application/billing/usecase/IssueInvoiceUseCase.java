package com.miroir.application.billing.usecase;

import com.miroir.application.shared.*;
import com.miroir.domain.billing.model.*;
import com.miroir.domain.billing.repository.*;

import java.time.Instant;
import java.util.*;

public class IssueInvoiceUseCase {

    private final BillingLedgerRepository ledger;

    private final BillingInvoiceRepository invoices;

    public IssueInvoiceUseCase(BillingLedgerRepository ledger, BillingInvoiceRepository invoices) {
        this.ledger = ledger;
        this.invoices = invoices;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Optional<BillingInvoice> execute(
            String owner, String cycle, List<String> included, Instant now) {
        return DomainFailures.translate(
                () -> {
                    var invoice =
                            BillingInvoice.issue(
                                    owner, cycle, ledger.unbilled(owner, included), now);
                    invoice.ifPresent(invoices::issue);
                    return invoice;
                });
    }
}
