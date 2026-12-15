package com.miroir.domain.commerce.model;

import java.time.Instant;

public record TransferOverdueNotice(
        String orderId,
        String shopOwnerId,
        String orderCode,
        String orderStatus,
        String paymentStatus,
        Instant expiresAt,
        boolean notified) {
    public boolean due(Instant now) {
        return !notified
                && "pending_confirmation".equals(orderStatus)
                && "pending_verification".equals(paymentStatus)
                && expiresAt != null
                && !expiresAt.isAfter(now);
    }
}
