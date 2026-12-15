package com.miroir.infrastructure.mongo.identity;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;

@Document("shops")
public record ShopDocument(
        @Id ObjectId mongoId,
        @Field("id") String businessId,
        String ownerId,
        String name,
        String slug,
        String status,
        Bank paymentSettings,
        Instant createdAt,
        Instant updatedAt) {
    public record Bank(
            Boolean bankTransferEnabled,
            String bankName,
            String accountHolder,
            String accountNumber,
            String qrImageUrl,
            String qrImagePublicId) {}
}
