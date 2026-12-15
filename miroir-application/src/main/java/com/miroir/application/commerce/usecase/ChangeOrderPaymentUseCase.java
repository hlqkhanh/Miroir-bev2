package com.miroir.application.commerce.usecase;

import com.miroir.application.commerce.OrderCommandContext;
import com.miroir.domain.commerce.model.Order;
import com.miroir.application.shared.ApiFailure;
import java.time.Instant;

public final class ChangeOrderPaymentUseCase {
    private final OrderCommandContext commands;

    public ChangeOrderPaymentUseCase(OrderCommandContext commands) {
        this.commands = commands;
    }

    public Order execute(String id, String ownerId, String action, String reason) {
        return commands.owner(
                id,
                ownerId,
                o -> {
                    var now = Instant.now();
                    switch (action) {
                        case "confirm_paid" -> o.confirmPayment(now);
                        case "reject_transfer" -> o.rejectTransfer(reason, now);
                        case "mark_refunded" -> o.refund(now);
                        default -> throw new ApiFailure(400, "Unknown payment action.");
                    }
                });
    }
}
