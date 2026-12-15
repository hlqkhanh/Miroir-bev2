package com.miroir.application.billing.usecase;

import com.miroir.application.shared.*;
import com.miroir.domain.billing.model.*;
import com.miroir.domain.billing.repository.*;

import java.time.Instant;
import java.util.UUID;

public class ReconcileCommissionUseCase {

    private final CommissionRepository orders;

    private final BillingLedgerRepository ledger;

    public ReconcileCommissionUseCase(CommissionRepository orders, BillingLedgerRepository ledger) {
        this.orders = orders;
        this.ledger = ledger;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public void execute(String id) {
        DomainFailures.translate(
                () -> {
                    var account = orders.findCommission(id).orElse(null);
                    if (account == null) return null;
                    var delta = account.reconcile();
                    orders.saveCommission(account);
                    if (delta.amount() != 0)
                        ledger.append(
                                new LedgerEntry(
                                        UUID.randomUUID().toString(),
                                        account.ownerId(),
                                        account.cycleId(),
                                        "commission",
                                        id,
                                        account.revision(),
                                        null,
                                        null,
                                        delta,
                                        Instant.now()));
                    return null;
                });
    }
}
