package com.miroir.infrastructure.mongo.catalog;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;
import java.util.List;

/** Product and inventory fields. Partial updates retain every other stored field. */
@Document("products")
public record ProductDocument(
        @Id ObjectId mongoId,
        @Field("id") String businessId,
        String shopId,
        String name,
        Double price,
        String status,
        String availability,
        Instant createdAt,
        Instant updatedAt,
        Boolean embeddingStale,
        List<Variant> variants) {
    public record Variant(@Field("id") String businessId, Boolean active, Long stockQuantity) {
        public boolean enabled() {
            return Boolean.TRUE.equals(active);
        }

        public long available() {
            return stockQuantity == null ? 0 : stockQuantity;
        }
    }

    public List<Variant> variantList() {
        return variants == null ? List.of() : variants;
    }
}
