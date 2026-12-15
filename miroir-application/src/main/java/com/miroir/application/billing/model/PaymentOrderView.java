package com.miroir.application.billing.model;

import com.miroir.domain.billing.model.*;

import java.time.Instant;

/** Read-only payment data. Unknown provider and legacy fields are owned by the response adapter. */
public interface PaymentOrderView {
    PaymentCheckout.State state();

    BillingOffer plan();

    String checkoutUrl();

    long remainingCredit();

    Instant createdAt();

    Instant paidAt();

    default String id() {
        return state().id();
    }

    default boolean paid() {
        return "paid".equals(state().status());
    }
}
