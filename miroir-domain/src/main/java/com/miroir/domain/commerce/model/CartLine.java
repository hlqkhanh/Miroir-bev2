package com.miroir.domain.commerce.model;

import static com.miroir.domain.shared.DomainViolation.*;

public record CartLine(String productId, String variantId, long quantity) {
    public CartLine {
        require(quantity > 0, Kind.INVALID_INPUT, "quantity must be a positive integer.");
    }

    public boolean matches(String product, String variant) {
        return productId.equals(product) && variantId.equals(variant);
    }
}
