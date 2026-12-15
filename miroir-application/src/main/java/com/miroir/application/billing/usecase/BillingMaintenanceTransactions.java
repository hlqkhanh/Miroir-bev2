package com.miroir.application.billing.usecase;

import com.miroir.application.billing.*;
import com.miroir.application.notification.NotificationSupport;

public class BillingMaintenanceTransactions {

    public BillingMaintenanceTransactions(
            BillingSupport billing, NotificationSupport notifications) {
        this.billing = billing;
        this.notifications = notifications;
    }

    private final BillingSupport billing;

    private final NotificationSupport notifications;

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public void remind(String id, java.util.Date now) {
        billing.remindCycle(id, now)
                .ifPresent(
                        owner ->
                                notifications.create(
                                        "shop",
                                        owner,
                                        "subscription_expiring",
                                        "Gói sắp hết hạn",
                                        "Gói shop còn dưới 3 ngày. Vào Gói & thanh toán để gia"
                                            + " hạn.",
                                        null,
                                        null));
        return;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public void overdue(String id, java.util.Date now) {
        billing.markOverdue(id, now)
                .ifPresent(
                        owner ->
                                notifications.create(
                                        "shop",
                                        owner,
                                        "billing_overdue",
                                        "Hóa đơn quá hạn",
                                        "Gói shop và Try-On tạm ngừng đến khi thanh toán hóa đơn.",
                                        null,
                                        null));
        return;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public void invoice(String owner, java.util.Date now, java.util.List<String> cycleIds) {
        billing.invoice(owner, null, now, cycleIds);
    }
}
