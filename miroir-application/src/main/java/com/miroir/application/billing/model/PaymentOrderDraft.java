package com.miroir.application.billing.model;

import com.miroir.domain.billing.model.*;

import java.time.Instant;

public record PaymentOrderDraft(
        PaymentCheckout.State state,
        BillingOffer plan,
        BillingQuote quote,
        String checkoutKey,
        String grantType,
        String grantedBy,
        boolean includeInvoiceId,
        Instant createdAt,
        Instant updatedAt) {}
