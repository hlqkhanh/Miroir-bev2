package com.miroir.application.commerce.usecase;

import com.miroir.application.commerce.OrderMaintenancePort;
import com.miroir.application.notification.NotificationSupport;

import java.time.Instant;

public class NotifyOverdueTransferUseCase {

    private final OrderMaintenancePort orders;

    private final NotificationSupport notifications;

    public NotifyOverdueTransferUseCase(
            OrderMaintenancePort orders, NotificationSupport notifications) {
        this.orders = orders;
        this.notifications = notifications;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public void execute(String id, Instant now) {
        {
            var notice = orders.transferNotice(id).orElse(null);
            if (notice != null && notice.due(now) && orders.claimTransferNotice(notice, now))
                notifications.create(
                        "shop",
                        notice.shopOwnerId(),
                        "transfer_overdue",
                        "Chuyển khoản chờ xác nhận quá hạn",
                        notice.orderCode() + " cần shop đối soát, đơn không bị tự hủy.",
                        id,
                        null);
            return;
        }
    }
}
