package com.miroir.infrastructure.mongo.billing;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

@Document("payment_orders")
public record PaymentOrderDocument(
        @Id ObjectId mongoId,
        @Field("id") String businessId,
        Long orderCode,
        String accountId,
        String accountType,
        String planCode,
        Long amount,
        String status,
        String invoiceId,
        String previousCycleId) {}
