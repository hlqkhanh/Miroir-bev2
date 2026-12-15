package com.miroir.domain.billing.model;

import com.miroir.domain.billing.SubscriptionPolicy;

import java.util.List;

/** Commercial terms shown to a shop and captured when it buys or receives a plan. */
public record BillingOffer(
        String code,
        String accountType,
        String name,
        String description,
        long amount,
        int durationMonths,
        int durationDays,
        double commissionRate,
        long tryOnQuota,
        long overagePrice,
        String tier,
        List<String> features,
        boolean trialEnabled,
        long defaultAmount,
        int defaultDurationDays,
        Long catalogAmount) {
    public BillingOffer {
        features = List.copyOf(features);
    }

    public static BillingOffer defaults(String requested) {
        String code = SubscriptionPolicy.normalize(requested);
        long amount =
                switch (code) {
                    case "STARTER_A" -> 99000;
                    case "STARTER_B" -> 199000;
                    case "GROWTH" -> 349000;
                    default -> -1;
                };
        if (amount < 0) return null;
        boolean growth = "GROWTH".equals(code);
        String name = growth ? "Growth" : "STARTER_A".equals(code) ? "Starter A" : "Starter B";
        return new BillingOffer(
                code,
                "shop_owner",
                name,
                name,
                amount,
                1,
                30,
                "STARTER_A".equals(code) ? 0.025 : 0,
                growth ? 60 : 30,
                growth ? 2500 : 3000,
                growth ? "growth" : "basic",
                SubscriptionPolicy.features(code),
                false,
                amount,
                30,
                null);
    }

    public BillingOffer override(
            String nextName, String nextDescription, List<String> nextFeatures, Long nextAmount) {
        return new BillingOffer(
                code,
                accountType,
                nextName == null || nextName.isBlank() ? name : nextName,
                nextDescription == null || nextDescription.isBlank()
                        ? description
                        : nextDescription,
                nextAmount == null ? amount : nextAmount,
                durationMonths,
                durationDays,
                commissionRate,
                tryOnQuota,
                overagePrice,
                tier,
                nextFeatures == null ? features : nextFeatures,
                false,
                defaultAmount,
                defaultDurationDays,
                catalogAmount);
    }

    public BillingOffer grant() {
        return priced(0, amount);
    }

    public BillingOffer priced(long price, Long catalogPrice) {
        return new BillingOffer(
                code,
                accountType,
                name,
                description,
                price,
                durationMonths,
                durationDays,
                commissionRate,
                tryOnQuota,
                overagePrice,
                tier,
                features,
                false,
                defaultAmount,
                defaultDurationDays,
                catalogPrice);
    }
}
