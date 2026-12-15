package com.miroir.domain.catalog.model;

import static com.miroir.domain.shared.DomainViolation.*;

/** Retains the existing catalog API's finite decimal prices. Checkout uses integer VND snapshots. */
public record ProductPrice(double amount) {
    public ProductPrice {
        require(
                Double.isFinite(amount) && amount >= 0,
                Kind.INVALID_INPUT,
                "price must be a non-negative number.");
    }
}
