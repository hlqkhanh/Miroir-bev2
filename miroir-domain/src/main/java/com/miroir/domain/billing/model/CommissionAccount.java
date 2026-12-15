package com.miroir.domain.billing.model;

import com.miroir.domain.shared.Money;

/** Reconciles the target commission; repeated reconciliation produces no duplicate debit. */
public final class CommissionAccount {
    private final String orderId, ownerId, cycleId;
    private final long subtotal, discount, refunds, originalAccrued, originalRevision;
    private final double rate;
    private final String orderStatus, paymentStatus;
    private long accrued, revision;

    public CommissionAccount(
            String orderId,
            String ownerId,
            String cycleId,
            long subtotal,
            long discount,
            long refunds,
            double rate,
            String orderStatus,
            String paymentStatus,
            long accrued,
            long revision) {
        this.orderId = orderId;
        this.ownerId = ownerId;
        this.cycleId = cycleId;
        this.subtotal = subtotal;
        this.discount = discount;
        this.refunds = refunds;
        this.rate = rate;
        this.orderStatus = orderStatus;
        this.paymentStatus = paymentStatus;
        this.originalAccrued = accrued;
        this.originalRevision = revision;
        this.accrued = accrued;
        this.revision = revision;
    }

    public Money reconcile() {
        if (rate == 0) return Money.zero();
        long net = Math.max(0, subtotal - discount);
        long target = 0;
        if ("delivered".equals(orderStatus)
                && ("paid".equals(paymentStatus) || "refunded".equals(paymentStatus)))
            target =
                    Math.max(
                            0,
                            Math.round(
                                    Math.max(
                                                    0,
                                                    net
                                                            - ("refunded".equals(paymentStatus)
                                                                    ? net
                                                                    : refunds))
                                            * rate));
        long delta = Math.subtractExact(target, accrued);
        if (delta != 0) {
            accrued = target;
            revision = Math.addExact(revision, 1);
        }
        return new Money(delta);
    }

    public String orderId() {
        return orderId;
    }

    public String ownerId() {
        return ownerId;
    }

    public String cycleId() {
        return cycleId;
    }

    public long accrued() {
        return accrued;
    }

    public long revision() {
        return revision;
    }

    public long originalAccrued() {
        return originalAccrued;
    }

    public long originalRevision() {
        return originalRevision;
    }
}
