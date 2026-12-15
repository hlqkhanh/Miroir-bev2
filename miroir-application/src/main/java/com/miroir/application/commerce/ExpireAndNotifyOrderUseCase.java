package com.miroir.application.commerce;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.commerce.usecase.*;
import com.miroir.application.notification.NotificationSupport;
import com.miroir.application.shared.*;

import java.util.*;

public class ExpireAndNotifyOrderUseCase {

    public ExpireAndNotifyOrderUseCase(
            OrderCommandContext commands, NotificationSupport notifications) {
        this.commands = commands;
        this.notifications = notifications;
    }

    private final OrderCommandContext commands;

    private final NotificationSupport notifications;

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public void execute(String candidate) {
        var changed =
                new com.miroir.application.commerce.usecase.ExpireOrderUseCase(commands)
                        .execute(candidate);
        if (changed.changes().contains(com.miroir.domain.commerce.model.Order.Field.STATUS))
            notifications.create(
                    "customer",
                    changed.original().userId(),
                    "order_expired",
                    "Đơn hàng hết hạn",
                    changed.original().code() + " đã hết hạn.",
                    changed.id(),
                    null);
        return;
    }
}
