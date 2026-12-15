package com.miroir.application.commerce.usecase;

import com.miroir.application.commerce.OrderCreationPort;
import com.miroir.domain.commerce.model.*;

import java.time.Instant;
import java.util.Map;

public final class PlaceOrderUseCase {
    private final OrderCreationPort orders;

    public PlaceOrderUseCase(OrderCreationPort orders) {
        this.orders = orders;
    }

    public Map<String, Object> execute(
            OrderDraft draft,
            Instant now,
            com.miroir.application.commerce.OrderPlacementSnapshot snapshot) {
        return orders.insert(Order.place(draft, now), snapshot);
    }
}
