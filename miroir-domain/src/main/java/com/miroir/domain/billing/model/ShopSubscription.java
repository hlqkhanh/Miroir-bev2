package com.miroir.domain.billing.model;

import static com.miroir.domain.shared.DomainViolation.*;
import java.time.*;
import java.util.*;

public final class ShopSubscription {
    public record State(
            String ownerId,
            String cycleId,
            String planCode,
            String status,
            Instant expiresAt,
            Instant suspendedAt,
            boolean pendingRenewal,
            boolean trialUsed,
            com.miroir.domain.shared.Money overagePrice) {
        public State(
                String ownerId,
                String cycleId,
                String planCode,
                String status,
                Instant expiresAt,
                Instant suspendedAt,
                boolean pendingRenewal,
                boolean trialUsed) {
            this(
                    ownerId,
                    cycleId,
                    planCode,
                    status,
                    expiresAt,
                    suspendedAt,
                    pendingRenewal,
                    trialUsed,
                    null);
        }
    }

    public record Activation(
            boolean renewal,
            String cycleId,
            String previousCycleId,
            Instant startsAt,
            Instant expiresAt,
            int anchorDay,
            ActivationPayment payment,
            Instant suspendedAt) {}

    private final State state;

    public ShopSubscription(State state) {
        this.state = state;
    }

    private String normalized(String code) {
        return code == null
                ? ""
                : Set.of("PRO_INSIGHT", "SHOP_OWNER_MONTHLY").contains(code) ? "GROWTH" : code;
    }

    public boolean active(Instant now) {
        return "active".equals(state.status())
                && !normalized(state.planCode()).isBlank()
                && !"FREE".equals(state.planCode())
                && state.expiresAt() != null
                && state.expiresAt().isAfter(now);
    }

    public void assertTryOn(Instant now) {
        require(
                active(now) && state.suspendedAt() == null,
                Kind.FORBIDDEN,
                "Shop Try-On is unavailable.");
    }

    public Activation activate(ActivationPayment payment, Instant now) {
        require(
                Objects.equals(state.cycleId(), payment.previousCycleId()),
                Kind.CONFLICT,
                "Subscription changed while payment was pending.");
        require(
                !"trial".equals(payment.grantType())
                        || (!state.trialUsed() && state.planCode() == null),
                Kind.CONFLICT,
                "Free trial has already been used or a plan was previously activated.");
        boolean renewal =
                payment.grantType() == null
                        && active(now)
                        && normalized(state.planCode()).equals(payment.plan().code());
        if (renewal) {
            require(!state.pendingRenewal(), Kind.CONFLICT, "A renewal is already scheduled.");
            return new Activation(
                    true,
                    state.cycleId(),
                    state.cycleId(),
                    now,
                    state.expiresAt(),
                    0,
                    payment,
                    state.suspendedAt());
        }
        var utc = now.atZone(ZoneOffset.UTC);
        int anchor = utc.getDayOfMonth();
        var next = utc.withDayOfMonth(1).plusMonths(1);
        var expiry =
                next.withDayOfMonth(Math.min(anchor, next.toLocalDate().lengthOfMonth()))
                        .toInstant();
        return new Activation(
                false,
                UUID.randomUUID().toString(),
                state.cycleId(),
                now,
                expiry,
                anchor,
                payment,
                state.suspendedAt());
    }

    public State state() {
        return state;
    }

    public record PendingRenewal(BillingPlan plan, Long orderCode) {}

    public record Renewal(
            String ownerId,
            String previousCycleId,
            String cycleId,
            Instant startsAt,
            Instant expiresAt,
            int anchorDay,
            PendingRenewal pending,
            Instant appliedAt) {}

    public java.util.Optional<Renewal> renew(
            BillingCycle cycle, PendingRenewal pending, Instant now) {
        if (!state.pendingRenewal() || !java.util.Objects.equals(state.cycleId(), cycle.id()))
            return java.util.Optional.empty();
        var start = cycle.expiresAt();
        var next = start.atZone(ZoneOffset.UTC).withDayOfMonth(1).plusMonths(1);
        var expiry =
                next.withDayOfMonth(Math.min(cycle.anchorDay(), next.toLocalDate().lengthOfMonth()))
                        .toInstant();
        return java.util.Optional.of(
                new Renewal(
                        state.ownerId(),
                        cycle.id(),
                        java.util.UUID.randomUUID().toString(),
                        start,
                        expiry,
                        cycle.anchorDay(),
                        pending,
                        now));
    }
}
