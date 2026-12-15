package com.miroir.domain.inventory;

import static com.miroir.domain.shared.DomainViolation.*;

public record StockReservation(
        String productId, String variantId, long quantity, String productName) {
    public StockReservation {
        require(quantity > 0, Kind.INVALID_INPUT, "quantity must be a positive integer.");
    }
}
