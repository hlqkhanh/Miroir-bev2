package com.miroir.application.commerce.usecase;

import com.miroir.application.commerce.OrderCommandContext;
import com.miroir.domain.commerce.model.Order;

public final class DecideOrderCancellationUseCase {
    private final OrderCommandContext commands;

    public DecideOrderCancellationUseCase(OrderCommandContext commands) {
        this.commands = commands;
    }

    public Order execute(String orderId, String ownerId, boolean approved, String reason) {
        return commands.owner(
                orderId,
                ownerId,
                o -> o.decideCancellation(approved, ownerId, reason, java.time.Instant.now()));
    }
}
