package com.miroir.application.reporting.model;

import java.time.Instant;
import java.util.Map;

public record ShopEventProjection(
        String id,
        String eventType,
        String shopId,
        String productId,
        String userId,
        Map<String, Object> metadata,
        Instant at) {}
