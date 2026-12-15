package com.miroir.infrastructure.mongo.commerce;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;
import java.util.List;

@Document("orders")
public record OrderDocument(
        @Id ObjectId mongoId,
        @Field("id") String businessId,
        String userId,
        String shopId,
        String orderCode,
        String orderStatus,
        String paymentStatus,
        String paymentMethod,
        String previousStatusBeforeCancelRequest,
        Instant expiresAt,
        Instant paymentDueAt,
        Instant transferReportedAt,
        Instant inventoryRestockedAt,
        List<Line> items,
        Discount discount) {
    public record Line(String productId, String variantId, Long quantity) {}

    public record Discount(String type) {}

    public List<Line> lines() {
        return items == null ? List.of() : items;
    }
}
