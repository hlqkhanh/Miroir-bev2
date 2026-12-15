package com.miroir.domain.inventory;

import java.time.Instant;
import java.util.Optional;

public interface InventoryRepository {
    Optional<InventoryItem> find(String productId, String variantId);

    void reserve(StockReservation request, Instant now);

    void restore(StockReservation request, Instant now);
}
