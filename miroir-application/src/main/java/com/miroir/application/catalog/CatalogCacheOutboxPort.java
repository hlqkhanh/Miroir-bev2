package com.miroir.application.catalog;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Durable transactional outbox for catalog cache invalidation across API/worker crashes. */
public interface CatalogCacheOutboxPort {
    record Batch(String token, List<String> eventIds, int maxAttempts) {}

    void recordInvalidation(String source, String entityId, Instant now);

    Optional<Batch> claimBatch(Instant now, int limit, Duration lease);

    boolean completeBatch(Batch batch, Instant now);

    void failBatch(Batch batch, String error, Instant nextAttemptAt);

    static CatalogCacheOutboxPort disabled() {
        return new CatalogCacheOutboxPort() {
            @Override
            public void recordInvalidation(String source, String entityId, Instant now) {}

            @Override
            public Optional<Batch> claimBatch(Instant now, int limit, Duration lease) {
                return Optional.empty();
            }

            @Override
            public boolean completeBatch(Batch batch, Instant now) {
                return false;
            }

            @Override
            public void failBatch(Batch batch, String error, Instant nextAttemptAt) {}
        };
    }
}
