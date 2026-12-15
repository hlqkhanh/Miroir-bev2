package com.miroir.application.billing.model;

import java.util.*;

/** Raw provider data is retained for audit; decisions consume the named fields. */
public record PaymentLinkResult(
        String checkoutUrl,
        String paymentLinkId,
        boolean checkoutUrlDefined,
        boolean paymentLinkIdDefined,
        Map<String, Object> providerData) {
    public PaymentLinkResult {
        providerData = Collections.unmodifiableMap(new LinkedHashMap<>(providerData));
    }
}
