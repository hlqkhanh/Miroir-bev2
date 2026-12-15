package com.miroir.domain.billing.model;

import com.miroir.domain.shared.Money;
import java.util.List;

public record BillingPlan(
        String code,
        String name,
        List<String> features,
        Money amount,
        double commissionRate,
        long tryOnQuota,
        Money overagePrice) {
    public BillingPlan {
        features = List.copyOf(features);
    }
}
