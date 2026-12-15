package com.miroir.domain.billing.model;

import com.miroir.domain.shared.Money;
import static com.miroir.domain.shared.DomainViolation.*;
import java.time.*;

public final class BillingCycle {
    private final String id, ownerId;
    private final long originalUsage, quota;
    private long used;
    private final Instant startsAt, expiresAt;
    private final int anchorDay;
    private final String originalStatus;
    private String status;
    private final boolean reminded;
    private Instant closedAt, reminderAt;

    public BillingCycle(String id, long used, long quota) {
        this(id, null, used, quota, null, null, 1, "open", false);
    }

    public BillingCycle(
            String id,
            String owner,
            long used,
            long quota,
            Instant starts,
            Instant expires,
            int anchor,
            String status,
            boolean reminded) {
        this.id = id;
        this.ownerId = owner;
        this.originalUsage = used;
        this.used = used;
        this.quota = quota;
        this.startsAt = starts;
        this.expiresAt = expires;
        this.anchorDay = anchor;
        this.originalStatus = status;
        this.status = status;
        this.reminded = reminded;
    }

    public UsageCharge consume(long quantity, Money price) {
        require(quantity > 0, Kind.INVALID_INPUT, "Usage must be positive.");
        long next = Math.addExact(used, quantity);
        long overage = Math.max(0, next - quota) - Math.max(0, used - quota);
        used = next;
        return new UsageCharge(quantity, overage, price, price.multiply(overage));
    }

    public boolean closeForPlanChange(Instant now) {
        if (!"open".equals(status)) return false;
        status = "closed";
        closedAt = now;
        return true;
    }

    public boolean closeIfExpired(Instant now) {
        return expiresAt != null && !expiresAt.isAfter(now) && closeForPlanChange(now);
    }

    public boolean remind(Instant now, boolean renewalScheduled) {
        if (!"open".equals(status)
                || reminded
                || reminderAt != null
                || renewalScheduled
                || expiresAt == null
                || !expiresAt.isAfter(now)
                || expiresAt.isAfter(now.plus(Duration.ofDays(3)))) return false;
        reminderAt = now;
        return true;
    }

    public String id() {
        return id;
    }

    public String ownerId() {
        return ownerId;
    }

    public long used() {
        return used;
    }

    public long originalUsage() {
        return originalUsage;
    }

    public Instant startsAt() {
        return startsAt;
    }

    public Instant expiresAt() {
        return expiresAt;
    }

    public int anchorDay() {
        return anchorDay;
    }

    public String originalStatus() {
        return originalStatus;
    }

    public String status() {
        return status;
    }

    public Instant closedAt() {
        return closedAt;
    }

    public Instant reminderAt() {
        return reminderAt;
    }
}
