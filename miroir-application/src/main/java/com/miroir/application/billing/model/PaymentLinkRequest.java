package com.miroir.application.billing.model;

import java.util.List;

public record PaymentLinkRequest(
        long orderCode,
        long amount,
        String description,
        String returnUrl,
        String cancelUrl,
        List<Item> items,
        String buyerEmail,
        String buyerName) {
    public record Item(String name, int quantity, long price) {}

    public PaymentLinkRequest {
        items = List.copyOf(items);
    }
}
