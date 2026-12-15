package com.miroir.application.commerce.usecase;

import com.miroir.application.commerce.OrderCommandContext;
import com.miroir.domain.commerce.model.Order;

public final class ReportOrderTransferUseCase {
    private final OrderCommandContext commands;

    public ReportOrderTransferUseCase(OrderCommandContext commands) {
        this.commands = commands;
    }

    public Order execute(String orderId, String userId) {
        return commands.customer(orderId, userId, o -> o.reportTransfer(java.time.Instant.now()));
    }
}
