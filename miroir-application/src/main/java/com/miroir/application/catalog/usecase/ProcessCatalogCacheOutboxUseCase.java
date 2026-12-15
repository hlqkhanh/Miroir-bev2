package com.miroir.application.catalog.usecase;

import com.miroir.application.catalog.CatalogCacheInvalidator;
import com.miroir.application.catalog.CatalogCacheOutboxPort;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Drains durable catalog invalidation outbox rows in coalesced batches.
 * Intentionally non-transactional so worker bookkeeping does not trigger commitTransaction listeners.
 */
public final class ProcessCatalogCacheOutboxUseCase {
    private static final int DEFAULT_BATCH_SIZE = 100;
    private static final Duration DEFAULT_LEASE = Duration.ofSeconds(60);
    private static final int DEFAULT_MAX_BATCHES_PER_RUN = 10;

    private final CatalogCacheOutboxPort outbox;
    private final CatalogCacheInvalidator invalidator;
    private final Clock clock;
    private final int batchSize;
    private final Duration lease;
    private final int maxBatchesPerRun;

    public ProcessCatalogCacheOutboxUseCase(
            CatalogCacheOutboxPort outbox,
            CatalogCacheInvalidator invalidator,
            Clock clock) {
        this(outbox, invalidator, clock, DEFAULT_BATCH_SIZE, DEFAULT_LEASE, DEFAULT_MAX_BATCHES_PER_RUN);
    }

    public ProcessCatalogCacheOutboxUseCase(
            CatalogCacheOutboxPort outbox,
            CatalogCacheInvalidator invalidator,
            Clock clock,
            int batchSize,
            Duration lease,
            int maxBatchesPerRun) {
        if (batchSize < 1 || batchSize > 1000)
            throw new IllegalArgumentException("Outbox batch size must be between 1 and 1000.");
        if (lease.isNegative() || lease.isZero() || lease.compareTo(Duration.ofMinutes(15)) > 0)
            throw new IllegalArgumentException("Outbox lease must be between 1ms and 15 minutes.");
        if (maxBatchesPerRun < 1 || maxBatchesPerRun > 100)
            throw new IllegalArgumentException("Outbox max batches per run must be between 1 and 100.");
        this.outbox = outbox;
        this.invalidator = invalidator;
        this.clock = clock;
        this.batchSize = batchSize;
        this.lease = lease;
        this.maxBatchesPerRun = maxBatchesPerRun;
    }

    public int runPending() {
        int completed = 0;
        for (int round = 0; round < maxBatchesPerRun; round++) {
            var claimed = outbox.claimBatch(clock.instant(), batchSize, lease);
            if (claimed.isEmpty()) break;
            var batch = claimed.get();
            boolean rotated;
            String failureMessage = "Redis catalog invalidation unavailable.";
            try {
                rotated = invalidator.invalidateNow();
            } catch (RuntimeException failure) {
                rotated = false;
                failureMessage = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
            }
            Instant finishedAt = clock.instant();
            if (!rotated) {
                outbox.failBatch(batch, failureMessage, finishedAt.plus(retryDelay(batch.maxAttempts() + 1)));
                break;
            }
            if (outbox.completeBatch(batch, finishedAt)) {
                completed += batch.eventIds().size();
            }
        }
        return completed;
    }

    static Duration retryDelay(int nextAttempt) {
        int shift = Math.min(5, Math.max(0, nextAttempt - 1));
        long seconds = Math.min(60L, 2L << shift);
        return Duration.ofSeconds(seconds);
    }
}
