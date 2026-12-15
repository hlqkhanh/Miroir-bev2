package com.miroir.domain.billing.model;

import java.time.Instant;

/** Legacy credit dates are separate from the expiry used to determine subscription activity. */
public record SubscriptionCredits(
        String planCode,
        String status,
        Instant activeUntil,
        Instant creditExpiresAt,
        Instant creditStartsAt,
        long amountPaid,
        boolean amountPaidDefined,
        long creditBalance,
        long prepaidRenewalAmount) {
    public boolean active(Instant now) {
        return "active".equals(status)
                && planCode != null
                && !planCode.isBlank()
                && !"FREE".equals(planCode)
                && activeUntil != null
                && activeUntil.isAfter(now);
    }
}
