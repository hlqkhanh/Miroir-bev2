package com.miroir.domain.billing.model;

import static com.miroir.domain.shared.DomainViolation.*;
import com.miroir.domain.shared.Money;
import java.time.Instant;

public final class PaymentCheckout {
    public record State(
            String id,
            long orderCode,
            String accountId,
            String accountType,
            String planCode,
            Money amount,
            String status,
            String invoiceId,
            String previousCycleId) {}

    private final State state;
    private String status, planCode, previousCycleId;
    private Instant updatedAt, paidAt;
    private boolean changed, snapshotChanged;

    public PaymentCheckout(State state) {
        this.state = state;
        status = state.status();
        planCode = state.planCode();
        previousCycleId = state.previousCycleId();
    }

    public static PaymentCheckout create(State state) {
        require(
                state.amount().amount() >= 0,
                Kind.INVALID_INPUT,
                "Payment amount cannot be negative.");
        return new PaymentCheckout(state);
    }

    public boolean isPaid() {
        return "paid".equals(status);
    }

    public boolean paidByProvider(String providerStatus, long received) {
        return "PAID".equals(providerStatus) && received >= state.amount().amount();
    }

    public boolean validWebhook(boolean success, String code, String providerCode, long received) {
        return success
                && "00".equals(code)
                && "00".equals(providerCode)
                && received == state.amount().amount();
    }

    public void providerStatus(String provider, Instant now) {
        if (isPaid()) return;
        var next = PaymentCheckoutPolicy.providerStatus(provider, status);
        if (!next.equals(status)) {
            status = next;
            changed = true;
            updatedAt = now;
        }
    }

    public void fail(Instant now) {
        if (!isPaid()) {
            status = "failed";
            changed = true;
            updatedAt = now;
        }
    }

    public void invoicePaid(Instant now) {
        if (!isPaid()) {
            status = "paid";
            paidAt = now;
            updatedAt = null;
            changed = true;
        }
    }

    public void migrateSnapshot(String plan, String previous) {
        planCode = plan;
        previousCycleId = previous;
        snapshotChanged = true;
    }

    public State original() {
        return state;
    }

    public String id() {
        return state.id();
    }

    public String status() {
        return status;
    }

    public String planCode() {
        return planCode;
    }

    public String previousCycleId() {
        return previousCycleId;
    }

    public boolean changed() {
        return changed;
    }

    public boolean snapshotChanged() {
        return snapshotChanged;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public Instant paidAt() {
        return paidAt;
    }
}
