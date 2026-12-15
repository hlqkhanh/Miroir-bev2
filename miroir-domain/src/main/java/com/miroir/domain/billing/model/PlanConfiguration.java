package com.miroir.domain.billing.model;

import static com.miroir.domain.shared.DomainViolation.*;
import com.miroir.domain.shared.Money;
import java.time.Instant;
import java.util.List;

public record PlanConfiguration(
        String code,
        String accountType,
        Money amount,
        String name,
        String description,
        List<String> features,
        Instant updatedAt) {
    public PlanConfiguration {
        features = List.copyOf(features);
    }

    public static void validate(double amount, boolean trialTypeValid, boolean trialEnabled) {
        require(
                Double.isFinite(amount)
                        && amount >= 0
                        && amount == Math.floor(amount)
                        && amount <= 9007199254740991d,
                Kind.INVALID_INPUT,
                "amount must be a non-negative integer.");
        require(trialTypeValid, Kind.INVALID_INPUT, "trialEnabled must be a boolean.");
        require(
                !trialEnabled,
                Kind.INVALID_INPUT,
                "Chương trình dùng thử đã kết thúc và không thể bật lại.");
    }
}
