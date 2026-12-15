package com.miroir.domain.commerce.model;

public enum PaymentStatus {
    COD_PENDING,
    AWAITING_TRANSFER,
    PENDING_VERIFICATION,
    PAID,
    REFUND_PENDING,
    REFUNDED;

    public String wire() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public static PaymentStatus from(String value) {
        return valueOf(value.toUpperCase(java.util.Locale.ROOT));
    }
}
