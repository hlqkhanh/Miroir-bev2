package com.miroir.domain.billing.model;

import java.time.Instant;

public record TryOnTaskOutcome(String taskId, Instant completedAt, Reason reason) {
    public enum Reason {
        COMPLETED_WITHOUT_IMAGES,
        PROVIDER_FAILED,
        ACCOUNT_CHANGED
    }
}
