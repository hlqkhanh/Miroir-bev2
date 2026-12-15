package com.miroir.application.billing.model;

import java.util.*;

public record PaymentProviderStatus(
        String status, long receivedAmount, Map<String, Object> providerData) {
    public PaymentProviderStatus {
        providerData = Collections.unmodifiableMap(new LinkedHashMap<>(providerData));
    }
}
