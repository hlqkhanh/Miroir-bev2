package com.miroir.application.billing.usecase;

import com.miroir.application.billing.*;
import com.miroir.application.shared.*;

import java.time.Instant;

public class ReconcileRefundBillingUseCase {

    private final BillingMaintenancePort candidates;

    private final BillingSupport billing;

    public ReconcileRefundBillingUseCase(
            BillingMaintenancePort candidates, BillingSupport billing) {
        this.candidates = candidates;
        this.billing = billing;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public void execute(String id, Instant now) {
        DomainFailures.translate(
                () -> {
                    var record = candidates.returnSync(id).orElse(null);
                    if (record == null
                            || !"refunded".equals(record.status())
                            || record.syncedAt() != null) return null;
                    billing.commission(record.orderId());
                    candidates.saveReturnSync(record.markSynced(now));
                    return null;
                });
    }
}
