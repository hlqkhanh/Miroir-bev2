package com.miroir.domain.inventory;

import static com.miroir.domain.shared.DomainViolation.*;

/** A stock position identified by a product and variant; quantity is never set by API callers. */
public record InventoryItem(
        String productId, String variantId, String shopId, boolean active, long available) {
    public void assertAvailable(long quantity) {
        require(quantity > 0, Kind.INVALID_INPUT, "quantity must be a positive integer.");
        require(active && available >= quantity, Kind.CONFLICT, "Insufficient stock.");
    }
}
