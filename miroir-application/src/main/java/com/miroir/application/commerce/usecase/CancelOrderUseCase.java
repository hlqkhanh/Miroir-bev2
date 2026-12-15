package com.miroir.application.commerce.usecase;

import com.miroir.application.commerce.OrderCommandContext;
import com.miroir.domain.commerce.model.Order;

public final class CancelOrderUseCase {
    private final OrderCommandContext commands;

    public CancelOrderUseCase(OrderCommandContext commands) {
        this.commands = commands;
    }

    public Order execute(String orderId, String userId, String reason) {
        return commands.customer(
                orderId,
                userId,
                o -> o.requestCancellation(userId, reason, java.time.Instant.now()));
    }
}
