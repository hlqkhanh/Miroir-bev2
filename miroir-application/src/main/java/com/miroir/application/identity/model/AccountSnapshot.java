package com.miroir.application.identity.model;

import com.miroir.domain.billing.SubscriptionPolicy;

import java.time.Instant;

/** Safe request identity; password hashes and document maps never enter the principal. */
public record AccountSnapshot(
        String id,
        String role,
        String email,
        String name,
        String status,
        SubscriptionAccess subscription) {
    public record SubscriptionAccess(
            String planCode, String status, Instant expiresAt, String cycleId, boolean suspended) {
        public static SubscriptionAccess empty() {
            return new SubscriptionAccess("", "", null, null, false);
        }

        public boolean active(Instant now) {
            return "active".equals(status)
                    && planCode != null
                    && !planCode.isBlank()
                    && !"FREE".equals(planCode)
                    && expiresAt != null
                    && expiresAt.isAfter(now);
        }

        public boolean growth(Instant now) {
            return active(now) && "GROWTH".equals(SubscriptionPolicy.normalize(planCode));
        }
    }
}
