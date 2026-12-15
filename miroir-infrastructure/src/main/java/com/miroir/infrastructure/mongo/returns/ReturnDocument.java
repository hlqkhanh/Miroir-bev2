package com.miroir.infrastructure.mongo.returns;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;
import java.util.List;

@Document("order_returns")
public record ReturnDocument(
        @Id ObjectId mongoId,
        @Field("id") String businessId,
        String orderId,
        String userId,
        String shopId,
        String status,
        String returnInstructions,
        Instant createdAt,
        Instant updatedAt,
        Instant inventoryRestockedAt,
        Long refundAmount,
        List<Line> items) {
    public record Line(String productId, String variantId, Long quantity, Long lineTotal) {}
}
