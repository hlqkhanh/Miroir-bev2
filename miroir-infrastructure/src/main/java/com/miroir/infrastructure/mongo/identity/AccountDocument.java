package com.miroir.infrastructure.mongo.identity;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;

/** Same schema shared by users, shop_owners and admin_users; role selects the collection. */
public record AccountDocument(
        @Id ObjectId mongoId,
        @Field("id") String businessId,
        String email,
        String name,
        String passwordHash,
        String status,
        Boolean profileCompleted,
        Boolean profileSkipped,
        Instant createdAt,
        Instant updatedAt) {}
