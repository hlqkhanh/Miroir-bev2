package com.miroir.domain.commerce.model;

import com.miroir.domain.shared.Money;
import static com.miroir.domain.shared.DomainViolation.*;

public record PricedOrderLine(String productId, String variantId, long quantity, Money unitPrice) {
    public PricedOrderLine {
        require(quantity > 0, Kind.INVALID_INPUT, "quantity must be a positive integer.");
        require(unitPrice.amount() >= 0, Kind.INVALID_INPUT, "Product price cannot be negative.");
    }

    public Money lineTotal() {
        return unitPrice.multiply(quantity);
    }
}
