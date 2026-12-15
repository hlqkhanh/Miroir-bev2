package com.miroir.domain.billing.model;

import static com.miroir.domain.shared.DomainViolation.*;
import java.time.Instant;

public record RefundBillingSync(String returnId, String orderId, String status, Instant syncedAt) {
    public RefundBillingSync markSynced(Instant now) {
        require(
                "refunded".equals(status),
                Kind.CONFLICT,
                "Only a refunded return can be reconciled.");
        return new RefundBillingSync(returnId, orderId, status, now);
    }
}
