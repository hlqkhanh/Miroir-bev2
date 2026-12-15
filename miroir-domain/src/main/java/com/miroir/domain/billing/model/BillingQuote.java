package com.miroir.domain.billing.model;

import com.miroir.domain.billing.SubscriptionPolicy;

import java.time.Instant;
import java.util.Objects;

public record BillingQuote(
        String planCode,
        String oldPlanCode,
        long planAmount,
        long proratedCredit,
        long existingCredit,
        long prepaidRenewalCredit,
        long appliedCredit,
        long payable,
        long remainingCredit,
        Instant quotedAt) {
    public static BillingQuote calculate(
            SubscriptionCredits current,
            BillingOffer offer,
            boolean force,
            Instant now,
            Instant activityNow) {
        boolean active = current.active(activityNow);
        String old = SubscriptionPolicy.normalize(current.planCode());
        boolean changing = active && (force || !Objects.equals(old, offer.code()));
        Instant expiry = current.creditExpiresAt() == null ? now : current.creditExpiresAt();
        Instant starts =
                current.creditStartsAt() == null
                        ? expiry.minusSeconds(30 * 86400L)
                        : current.creditStartsAt();
        long remaining = changing ? Math.max(0, expiry.toEpochMilli() - now.toEpochMilli()) : 0;
        long duration = changing ? Math.max(1, expiry.toEpochMilli() - starts.toEpochMilli()) : 1;
        var oldOffer = BillingOffer.defaults(old);
        long paid =
                current.amountPaidDefined()
                        ? current.amountPaid()
                        : oldOffer == null ? 0 : oldOffer.amount();
        long prorated =
                changing ? Math.max(0, Math.round(paid * (double) remaining / duration)) : 0;
        long credit = Math.max(0, current.creditBalance());
        long prepaid = changing || !active ? Math.max(0, current.prepaidRenewalAmount()) : 0;
        long applied = Math.min(offer.amount(), prorated + credit + prepaid);
        return new BillingQuote(
                offer.code(),
                old.isBlank() ? null : old,
                offer.amount(),
                prorated,
                credit,
                prepaid,
                applied,
                offer.amount() - applied,
                prorated + credit + prepaid - applied,
                now);
    }
}
