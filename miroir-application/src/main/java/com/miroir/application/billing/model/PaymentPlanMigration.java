package com.miroir.application.billing.model;

import com.miroir.domain.billing.model.BillingOffer;

public record PaymentPlanMigration(
        BillingOffer plan, String previousCycleId, long remainingCredit) {}
