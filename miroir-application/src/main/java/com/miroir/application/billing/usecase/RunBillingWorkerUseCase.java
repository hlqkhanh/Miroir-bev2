package com.miroir.application.billing.usecase;

import com.miroir.application.billing.*;
import com.miroir.application.notification.NotificationSupport;
import com.miroir.application.styling.TryOnReconciliationPort;

import java.time.Instant;
import java.util.Date;

public final class RunBillingWorkerUseCase {

    private final BillingMaintenancePort queue;

    private final BillingSupport billing;

    private final TryOnReconciliationPort tryon;

    private final NotificationSupport notifications;

    private final ReconcileRefundBillingUseCase refunds;

    public RunBillingWorkerUseCase(
            BillingMaintenancePort queue,
            BillingSupport billing,
            TryOnReconciliationPort tryon,
            NotificationSupport notifications,
            com.miroir.application.billing.usecase.ReconcileRefundBillingUseCase
                    transactionalReconcileRefundBillingUseCase,
            BillingMaintenanceTransactions billingMaintenanceTransactions) {
        this.queue = queue;
        this.billing = billing;
        this.tryon = tryon;
        this.notifications = notifications;
        refunds = transactionalReconcileRefundBillingUseCase;
        this.billingMaintenanceTransactions = billingMaintenanceTransactions;
    }

    private void attempt(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            System.getLogger(getClass().getName())
                    .log(
                            System.Logger.Level.ERROR,
                            "Billing reconciliation failed: " + e.getClass().getSimpleName());
        }
    }

    public void execute() {
        var at = Instant.now();
        var now = Date.from(at);
        for (String id : queue.ordersToSync()) attempt(() -> billing.commission(id));
        for (String id : queue.returnsToSync()) attempt(() -> refunds.execute(id, at));
        for (String id : queue.expiringCycles(at)) billingMaintenanceTransactions.remind(id, now);
        for (String id : queue.expiredCycles(at)) billing.closeExpiredCycle(id, now);
        for (String id : queue.overdueInvoices(at)) billingMaintenanceTransactions.overdue(id, now);
        for (String id : queue.pendingTryOnTasks(at)) attempt(() -> tryon.reconcile(id, now));
        var pending = queue.closedCycleInvoices();
        for (String owner : pending.ownerIds())
            billingMaintenanceTransactions.invoice(owner, now, pending.cycleIds());
    }

    private final BillingMaintenanceTransactions billingMaintenanceTransactions;
}
