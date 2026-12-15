package com.miroir.application.commerce;

/** Display values are separate from the integer VND amounts validated by OrderDraft. */
public record OrderItemSnapshot(
        String productId,
        String variantId,
        String name,
        String imageUrl,
        String sku,
        String color,
        String size,
        Number unitPrice,
        long quantity,
        long lineTotal) {}
