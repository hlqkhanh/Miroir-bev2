package com.miroir.domain.billing.model;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

public record LegacySubscription(
        String ownerId, String planCode, String cycleId, String status, Instant expiresAt) {
    public record Migration(
            String ownerId,
            String cycleId,
            Instant startsAt,
            Instant expiresAt,
            long quota,
            Instant migratedAt) {}

    public Optional<Migration> migrate(Instant now) {
        if (!isLegacyPlan(planCode)
                || cycleId != null
                || !"active".equals(status)
                || expiresAt == null
                || !expiresAt.isAfter(now)) return Optional.empty();
        var code =
                "legacy:"
                        + ownerId
                        + ":"
                        + DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
                                .withZone(ZoneOffset.UTC)
                                .format(expiresAt);
        long remaining = Math.max(0, expiresAt.toEpochMilli() - now.toEpochMilli());
        long quota = Math.max(0, (long) Math.ceil(60d * remaining / (30 * 86400000L)));
        return Optional.of(
                new Migration(
                        ownerId,
                        code,
                        expiresAt.minus(Duration.ofDays(30)),
                        expiresAt,
                        quota,
                        now));
    }

    public static boolean isLegacyPlan(String code) {
        return "SHOP_OWNER_MONTHLY".equals(code);
    }
}
