package com.miroir.domain.commerce.model;

import com.miroir.domain.shared.DomainViolation;

public enum OrderStatus {
    PENDING_CONFIRMATION,
    CONFIRMED,
    PREPARING,
    SHIPPING,
    DELIVERED,
    CANCEL_REQUESTED,
    CANCELLED,
    EXPIRED;

    public String wire() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public static OrderStatus from(String value) {
        try {
            return valueOf(value.toUpperCase(java.util.Locale.ROOT));
        } catch (RuntimeException e) {
            throw new DomainViolation(
                    DomainViolation.Kind.CONFLICT, "Invalid order status transition.");
        }
    }

    public boolean terminal() {
        return this == DELIVERED || this == CANCELLED || this == EXPIRED;
    }
}
