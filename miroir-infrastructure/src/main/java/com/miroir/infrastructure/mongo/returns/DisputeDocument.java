package com.miroir.infrastructure.mongo.returns;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;

@Document("order_disputes")
public record DisputeDocument(
        @Id ObjectId mongoId,
        @Field("id") String businessId,
        String orderId,
        String userId,
        String shopId,
        String type,
        String status,
        Instant createdAt,
        Instant updatedAt) {}
