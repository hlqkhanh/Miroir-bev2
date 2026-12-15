package com.miroir.domain.billing.model;

import com.miroir.domain.shared.Money;
import java.time.Instant;

public record TryOnRegistration(
        String taskId,
        String shopId,
        String productId,
        String userId,
        String ownerId,
        String cycleId,
        Money overagePrice,
        Instant createdAt) {}
