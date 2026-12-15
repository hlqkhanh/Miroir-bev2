package com.miroir.infrastructure.mongo.commerce;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;
import java.util.List;

@Document("carts")
public record CartDocument(
        @Id ObjectId mongoId,
        @Field("id") String businessId,
        String userId,
        String addressId,
        List<Line> items,
        Instant createdAt,
        Instant updatedAt) {
    public record Line(String productId, String variantId, Long quantity) {}

    public List<Line> lines() {
        return items == null ? List.of() : items;
    }
}
