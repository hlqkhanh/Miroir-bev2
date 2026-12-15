package com.miroir.application.billing.model;

import com.miroir.domain.billing.model.SubscriptionCredits;

public record BillingAccount(
        String id,
        String name,
        String email,
        String status,
        String accountType,
        String cycleId,
        boolean pendingRenewal,
        boolean suspended,
        SubscriptionCredits credits) {}
