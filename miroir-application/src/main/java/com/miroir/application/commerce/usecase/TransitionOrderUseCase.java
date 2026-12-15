package com.miroir.application.commerce.usecase;

import com.miroir.application.commerce.OrderCommandContext;
import com.miroir.domain.commerce.model.Order;

public final class TransitionOrderUseCase {
    private final OrderCommandContext commands;

    public TransitionOrderUseCase(OrderCommandContext commands) {
        this.commands = commands;
    }

    public Order execute(String orderId, String ownerId, String status, String reason) {
        return commands.owner(
                orderId,
                ownerId,
                o ->
                        o.transition(
                                com.miroir.domain.commerce.model.OrderStatus.from(status),
                                ownerId,
                                reason,
                                java.time.Instant.now()));
    }
}
