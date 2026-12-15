package com.miroir.application.returns;

import com.miroir.domain.returns.ReturnPolicy;

import java.time.Instant;
import java.util.List;

public record ReturnOrderSnapshot(
        String id,
        String orderCode,
        String userId,
        String shopId,
        String orderStatus,
        String paymentStatus,
        Instant deliveredAt,
        Instant updatedAt,
        String shopName,
        List<Item> items,
        ReturnPolicy.Discount discount) {
    public ReturnOrderSnapshot {
        items = List.copyOf(items);
    }

    public record Item(
            String productId,
            String variantId,
            String name,
            String imageUrl,
            String sku,
            String color,
            String size,
            long quantity,
            Number unitPrice) {
        public ReturnPolicy.PurchasedLine purchased() {
            return new ReturnPolicy.PurchasedLine(productId, variantId, quantity);
        }

        public long priceAmount() {
            return unitPrice == null ? 0 : unitPrice.longValue();
        }
    }
}
