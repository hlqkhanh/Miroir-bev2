package com.miroir.application.billing.model;

import java.util.*;
import static com.miroir.domain.shared.Values.*;

/** Typed values verified by the provider adapter; raw provider fields are audit/response data only. */
public record VerifiedPayment(
        long orderCode, long amount, String code, Map<String, Object> providerData) {
    public VerifiedPayment {
        providerData = Collections.unmodifiableMap(new LinkedHashMap<>(providerData));
    }

    public static VerifiedPayment fromProvider(Map<String, Object> data) {
        return new VerifiedPayment(
                number(data.get("orderCode")),
                number(data.get("amount")),
                text(data, "code"),
                data);
    }
}
