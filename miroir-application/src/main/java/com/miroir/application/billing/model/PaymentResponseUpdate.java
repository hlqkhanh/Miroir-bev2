package com.miroir.application.billing.model;

import java.time.Instant;
import java.util.Map;

/** Transient response fields, including expiry returned by a just-completed activation. */
public record PaymentResponseUpdate(
        String status,
        Instant paidAt,
        Instant subscriptionExpiresAt,
        boolean includeExpiry,
        Map<String, Object> providerStatus,
        PaymentLinkResult link) {
    public static PaymentResponseUpdate unchanged() {
        return new PaymentResponseUpdate(null, null, null, false, null, null);
    }
}
