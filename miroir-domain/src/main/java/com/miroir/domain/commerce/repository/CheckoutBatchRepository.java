package com.miroir.domain.commerce.repository;

import java.time.Instant;

public interface CheckoutBatchRepository {
    void claim(String userId, String idempotencyKey, Instant now);
}
