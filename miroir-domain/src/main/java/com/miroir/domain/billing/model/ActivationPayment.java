package com.miroir.domain.billing.model;

import com.miroir.domain.shared.Money;

public record ActivationPayment(
        String id,
        String ownerId,
        long orderCode,
        String previousCycleId,
        BillingPlan plan,
        String grantType,
        String grantedBy,
        Money remainingCredit) {}
