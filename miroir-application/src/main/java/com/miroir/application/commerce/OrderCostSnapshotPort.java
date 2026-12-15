package com.miroir.application.commerce;

import java.util.List;
import java.time.Instant;

public interface OrderCostSnapshotPort {
    record Line(String variantId, String productId, long quantity, Object legacyCostPrice) {}

    void save(String orderId, String shopId, List<Line> lines, Instant now);
}
