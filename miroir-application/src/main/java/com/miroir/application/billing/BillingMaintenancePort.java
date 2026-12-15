package com.miroir.application.billing;

import com.miroir.domain.billing.model.RefundBillingSync;
import java.time.Instant;
import java.util.*;

public interface BillingMaintenancePort {
    List<String> ordersToSync();

    List<String> returnsToSync();

    Optional<RefundBillingSync> returnSync(String id);

    void saveReturnSync(RefundBillingSync sync);

    List<String> expiringCycles(Instant now);

    List<String> expiredCycles(Instant now);

    List<String> overdueInvoices(Instant now);

    List<String> pendingTryOnTasks(Instant now);

    record PendingInvoices(List<String> cycleIds, List<String> ownerIds) {
        public PendingInvoices {
            cycleIds = List.copyOf(cycleIds);
            ownerIds = List.copyOf(ownerIds);
        }
    }

    PendingInvoices closedCycleInvoices();
}
