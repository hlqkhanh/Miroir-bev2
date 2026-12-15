package com.miroir.application.commerce.usecase;

import com.miroir.application.commerce.OrderCommandContext;
import com.miroir.domain.commerce.model.Order;

public final class ExpireOrderUseCase {
    private final OrderCommandContext commands;

    public ExpireOrderUseCase(OrderCommandContext commands) {
        this.commands = commands;
    }

    public Order execute(String orderId) {
        return commands.expire(orderId, java.time.Instant.now());
    }
}
