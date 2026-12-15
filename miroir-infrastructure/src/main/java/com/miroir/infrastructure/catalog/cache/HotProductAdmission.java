package com.miroir.infrastructure.catalog.cache;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

/** Bounded request-frequency metadata only; product payloads remain in Redis. */
public final class HotProductAdmission {
    private final Cache<String, AtomicInteger> reads;
    private final int threshold;

    public HotProductAdmission(int threshold, Duration window, long maximumProducts) {
        this(threshold, window, maximumProducts, Ticker.systemTicker());
    }

    HotProductAdmission(int threshold, Duration window, long maximumProducts, Ticker ticker) {
        if (threshold < 1 || window.isZero() || window.isNegative() || maximumProducts < 1)
            throw new IllegalArgumentException("Hot-product settings must be positive.");
        this.threshold = threshold;
        reads = Caffeine.newBuilder()
                .maximumSize(maximumProducts)
                .expireAfterWrite(window)
                .ticker(ticker)
                .build();
    }

    public void record(String productId) {
        // Mutate the counter, not the cache entry: reads do not extend its fixed window.
        reads.get(productId, ignored -> new AtomicInteger())
                .updateAndGet(count -> count >= threshold ? threshold : count + 1);
    }

    public boolean isHot(String productId) {
        var count = reads.getIfPresent(productId);
        return count != null && count.get() >= threshold;
    }

    public long trackedProducts() {
        reads.cleanUp();
        return reads.estimatedSize();
    }
}
