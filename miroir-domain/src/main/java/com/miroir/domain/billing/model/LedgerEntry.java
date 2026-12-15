package com.miroir.domain.billing.model;

import com.miroir.domain.shared.Money;
import java.time.Instant;

public record LedgerEntry(
        String id,
        String ownerId,
        String cycleId,
        String type,
        String referenceId,
        Long revision,
        Long quantity,
        Money unitPrice,
        Money amount,
        Instant createdAt) {}
