package com.miroir.domain.billing.model;

import static com.miroir.domain.shared.DomainViolation.*;
import java.util.Objects;

public final class PaymentCheckoutPolicy {
    private PaymentCheckoutPolicy() {}

    public static void planExists(boolean invoice, boolean plan) {
        require(invoice || plan, Kind.INVALID_INPUT, "Invalid payment plan.");
    }

    public static void accountPlan(
            String planAccount,
            String account,
            boolean pendingRenewal,
            String currentPlan,
            String chosen) {
        require(
                Objects.equals(planAccount, account),
                Kind.FORBIDDEN,
                "This payment plan is not available for this account.");
        require(
                !pendingRenewal || !Objects.equals(currentPlan, chosen),
                Kind.CONFLICT,
                "A renewal is already scheduled.");
    }

    public static void reuse(boolean same, String status) {
        require(
                same,
                Kind.CONFLICT,
                "pending".equals(status)
                        ? "Complete or cancel the existing plan checkout first."
                        : "Subscription changed; refresh before choosing a new plan.");
    }

    public static String providerStatus(String status, String current) {
        return switch (status) {
            case "CANCELLED" -> "cancelled";
            case "EXPIRED" -> "expired";
            case "FAILED" -> "failed";
            default -> current;
        };
    }

    public enum GrantDecision {
        ALLOWED,
        INVALID,
        DISCONTINUED
    }

    public static GrantDecision grant(String type) {
        return "admin_grant".equals(type)
                ? GrantDecision.ALLOWED
                : "trial".equals(type) ? GrantDecision.DISCONTINUED : GrantDecision.INVALID;
    }
}
