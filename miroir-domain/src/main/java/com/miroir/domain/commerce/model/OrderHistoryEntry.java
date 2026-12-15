package com.miroir.domain.commerce.model;

import java.time.Instant;

public record OrderHistoryEntry(
        OrderStatus status, String actorType, String actorId, String note, Instant createdAt) {}
