package com.miroir.application.commerce;

import com.miroir.application.shipping.model.RecipientSnapshot;
import com.miroir.application.shipping.model.ShippingQuote;
import com.miroir.domain.commerce.model.CartPricing;

import java.time.Instant;
import java.util.List;

/** Immutable data captured at checkout, independent of HTTP JSON and BSON documents. */
public record OrderPlacementSnapshot(
        String idempotencyKey,
        CheckoutQueries.Shop shop,
        CheckoutQueries.OwnerBilling billing,
        RecipientSnapshot recipient,
        List<OrderItemSnapshot> items,
        ShippingQuote shipping,
        CartPricing.WelcomeDiscount discount,
        Instant placedAt) {
    public OrderPlacementSnapshot {
        items = List.copyOf(items);
    }
}
