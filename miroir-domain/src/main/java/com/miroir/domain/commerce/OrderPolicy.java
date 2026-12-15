package com.miroir.domain.commerce;

import java.util.*;

public final class OrderPolicy {
    private OrderPolicy() {}

    public static final Set<String> FINAL = Set.of("delivered", "cancelled", "expired");
    private static final Map<String, Set<String>> NEXT =
            Map.of(
                    "pending_confirmation",
                    Set.of("confirmed", "cancelled"),
                    "confirmed",
                    Set.of("preparing", "cancelled"),
                    "preparing",
                    Set.of("shipping", "cancelled"),
                    "shipping",
                    Set.of("delivered", "cancelled"));

    public static boolean canTransition(String current, String next) {
        return NEXT.getOrDefault(current, Set.of()).contains(next);
    }

    public static String cancellationPayment(String payment) {
        return "paid".equals(payment) ? "refund_pending" : payment;
    }
}
