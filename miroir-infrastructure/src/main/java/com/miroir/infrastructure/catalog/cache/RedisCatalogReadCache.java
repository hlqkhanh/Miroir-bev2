package com.miroir.infrastructure.catalog.cache;

import com.miroir.application.catalog.CatalogReadCache;
import com.miroir.application.catalog.CatalogCacheInvalidator;
import com.miroir.application.catalog.CatalogCacheUnavailable;
import com.miroir.application.catalog.CatalogCacheKeys;

import io.micrometer.core.instrument.MeterRegistry;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * Redis-backed public projections coordinated by Redisson RLock (no local single-flight).
 * Shared Redis generation coordinates invalidation across API and worker processes.
 * A bounded Redis lease coordinates cold loads and background refreshes.
 * Soft-expired entries remain readable only within their generation until hard expiry.
 */
public final class RedisCatalogReadCache implements CatalogReadCache, CatalogCacheInvalidator, AutoCloseable {
    private final StringRedisTemplate redis;
    private final RedissonClient locks;
    private final MeterRegistry metrics;
    private final Duration ttl;
    private final Duration staleWindow;
    private final ThreadPoolExecutor refreshExecutor;
    private final String prefix;
    private final AtomicBoolean pendingInvalidation = new AtomicBoolean();
    private final String generationKey;
    private volatile long retryRedisAfter;
    private static final int MAX_BYTES = 1024 * 1024;
    private final HotProductAdmission hotProducts;
    private final int productMaxBytes;
    private final Duration lockLease;
    private final Duration lockWait;
    // Redis time determines freshness on every instance; key TTL is the hard expiry.
    private static final DefaultRedisScript<String> READ = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) ~= ARGV[1] then return nil end
            local value = redis.call('GET', KEYS[2])
            if not value then return nil end
            local split = string.find(value, '\\n', 1, true)
            if not split then return 'C' end
            local freshUntil = tonumber(string.sub(value, 1, split - 1))
            if not freshUntil then return 'C' end
            local time = redis.call('TIME')
            local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
            local state = 'S'
            if now < freshUntil then state = 'F' end
            return state .. string.sub(value, split + 1)
            """, String.class);

    private static final DefaultRedisScript<Long> PUBLISH = new DefaultRedisScript<>("""
            if redis.call('HEXISTS', KEYS[1], ARGV[1]) == 1
                and redis.call('GET', KEYS[2]) == ARGV[2] then
                local time = redis.call('TIME')
                local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
                local value = tostring(now + tonumber(ARGV[4])) .. '\\n' .. ARGV[3]
                redis.call('SET', KEYS[3], value, 'PX', ARGV[5])
                return 1
            end
            return 0
            """, Long.class);

    private record CachedValue<T>(T value, boolean fresh) {}

    public RedisCatalogReadCache(
            StringRedisTemplate redis, RedissonClient locks, MeterRegistry metrics, Duration ttl, String namespace) {
        this(redis, locks, metrics, ttl, namespace,
                new HotProductAdmission(3, Duration.ofSeconds(60), 10_000), 64 * 1024);
    }

    public RedisCatalogReadCache(
            StringRedisTemplate redis,
            RedissonClient locks,
            MeterRegistry metrics,
            Duration ttl,
            String namespace,
            HotProductAdmission hotProducts,
            int productMaxBytes) {
        this(redis, locks, metrics, ttl, namespace, hotProducts, productMaxBytes,
                Duration.ofSeconds(10), Duration.ofSeconds(2));
    }

    public RedisCatalogReadCache(
            StringRedisTemplate redis,
            RedissonClient locks,
            MeterRegistry metrics,
            Duration ttl,
            String namespace,
            HotProductAdmission hotProducts,
            int productMaxBytes,
            Duration lockLease,
            Duration lockWait) {
        this(redis, locks, metrics, ttl, namespace, hotProducts, productMaxBytes,
                lockLease, lockWait, Duration.ofSeconds(60), 2, 32);
    }

    public RedisCatalogReadCache(
            StringRedisTemplate redis,
            RedissonClient locks,
            MeterRegistry metrics,
            Duration ttl,
            String namespace,
            HotProductAdmission hotProducts,
            int productMaxBytes,
            Duration lockLease,
            Duration lockWait,
            Duration staleWindow,
            int refreshThreads,
            int refreshQueueCapacity) {
        if (ttl.isNegative() || ttl.isZero() || ttl.compareTo(Duration.ofMinutes(5)) > 0)
            throw new IllegalArgumentException("Catalog TTL must be greater than 0 and at most 5 minutes.");
        if (productMaxBytes < 1 || productMaxBytes > MAX_BYTES)
            throw new IllegalArgumentException("Product cache entry limit must be between 1 byte and 1 MB.");
        if (staleWindow.isNegative() || staleWindow.compareTo(Duration.ofMinutes(10)) > 0) {
            throw new IllegalArgumentException("Stale window must be between 0 and 10 minutes.");
        }
        if (refreshThreads < 1 || refreshThreads > 8 || refreshQueueCapacity < 1 || refreshQueueCapacity > 256) {
            throw new IllegalArgumentException("Refresh worker/queue limits must be between 1-8 and 1-256.");
        }
        this.staleWindow = staleWindow;
        this.refreshExecutor = new ThreadPoolExecutor(
                refreshThreads,
                refreshThreads,
                30,
                TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(refreshQueueCapacity),
                Thread.ofPlatform().daemon(true).name("catalog-refresh-", 0).factory(),
                new ThreadPoolExecutor.AbortPolicy());
        this.redis = redis;
        this.locks = locks;
        this.metrics = metrics;
        this.ttl = ttl;
        this.hotProducts = hotProducts;
        this.productMaxBytes = productMaxBytes;
        if (lockLease.toMillis() < 1 || lockWait.isNegative())
            throw new IllegalArgumentException("Cache lock lease must be positive; wait must not be negative.");
        this.lockLease = lockLease;
        this.lockWait = lockWait;
        metrics.gauge("miroir.catalog.product.cache.tracked", hotProducts,
                HotProductAdmission::trackedProducts);
        // v4 stores soft-expiry metadata with each payload; v3 raw JSON is never reused.
        prefix = namespace + ":v4:";
        generationKey = prefix + "generation";
    }

    @Override
    public <T> T get(String key, Codec<T> codec, Supplier<T> loader) {
        return get(key, codec, loader, null);
    }

    @Override
    public <T> T getHotProduct(String productId, Codec<T> codec, Supplier<T> loader) {
        if (productId.length() > 1024) {
            count("bypass", productId);
            return loader.get();
        }
        hotProducts.record(productId);
        return get(CatalogCacheKeys.product(productId), codec, loader, productId);
    }

    private <T> T get(String key, Codec<T> codec, Supplier<T> loader, String productId) {
        if (key.length() > 2048) {
            count("bypass", productId);
            return loader.get();
        }
        String revision = revision(productId);
        if (revision == null) {
            throw unavailableResponse();
        }
        String dataKey = prefix + "data:" + revision + ":" + hash(key);
        CachedValue<T> cached = reusable(dataKey, revision, codec, productId);
        if (cached != null) {
            if (cached.fresh()) {
                count("hit", productId);
            } else {
                count("stale", productId);
                refreshLater(dataKey, revision, codec, loader, productId);
            }
            return cached.value();
        }
        count("miss", productId);
        return coordinatedLoad(dataKey, revision, codec, loader, productId);
    }

    private <T> T coordinatedLoad(
            String dataKey,
            String revision,
            Codec<T> codec,
            Supplier<T> loader,
            String productId) {
        if (System.nanoTime() < retryRedisAfter) {
            throw unavailableResponse();
        }
        String lockKey = lockKey(dataKey);
        RLock lock;
        boolean acquired;
        try {
            lock = locks.getLock(lockKey);
            lockCount("attempt");
            acquired = lock.tryLock(lockWait.toMillis(), lockLease.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw unavailableResponse();
        } catch (RuntimeException failure) {
            unavailable(productId);
            lockCount("redis_error");
            throw unavailableResponse();
        }
        if (!acquired) {
            lockCount("timeout");
            CachedValue<T> cached = reusable(dataKey, revision, codec, productId);
            if (cached != null) {
                lockCount("reused");
                if (!cached.fresh()) {
                    refreshLater(dataKey, revision, codec, loader, productId);
                    count("stale", productId);
                }
                return cached.value();
            }
            throw unavailableResponse();
        }
        lockCount("acquired");
        try {
            if (!revision.equals(revision(productId))) {
                throw unavailableResponse();
            }
            CachedValue<T> cached = reusable(dataKey, revision, codec, productId);
            if (cached != null) {
                lockCount("reused");
                if (!cached.fresh()) {
                    refreshLater(dataKey, revision, codec, loader, productId);
                    count("stale", productId);
                }
                return cached.value();
            }
            if (System.nanoTime() < retryRedisAfter) {
                throw unavailableResponse();
            }
            return load(dataKey, lockKey, revision, owner(), codec, loader, productId, "locked");
        } finally {
            release(lock, productId);
        }
    }

    private <T> void refreshLater(
            String dataKey,
            String revision,
            Codec<T> codec,
            Supplier<T> loader,
            String productId) {
        try {
            refreshExecutor.execute(() -> refresh(dataKey, revision, codec, loader, productId));
            refreshCount("scheduled");
        } catch (RejectedExecutionException full) {
            // A stale response remains usable even if the bounded refresh queue is full.
            refreshCount("rejected");
        }
    }

    private <T> void refresh(
            String dataKey,
            String revision,
            Codec<T> codec,
            Supplier<T> loader,
            String productId) {
        RLock lock = null;
        boolean acquired = false;
        try {
            if (!revision.equals(revision(productId))) {
                refreshCount("generation_changed");
                return;
            }
            lock = locks.getLock(lockKey(dataKey));
            // The background thread owns, publishes and releases its own Redisson lease.
            acquired = lock.tryLock(0, lockLease.toMillis(), TimeUnit.MILLISECONDS);
            if (!acquired) {
                refreshCount("busy");
                return;
            }
            if (!revision.equals(revision(productId))) {
                refreshCount("generation_changed");
                return;
            }
            CachedValue<T> cached = reusable(dataKey, revision, codec, productId);
            if (cached != null && cached.fresh()) {
                refreshCount("already_fresh");
                return;
            }
            if (System.nanoTime() < retryRedisAfter) {
                refreshCount("redis_error");
                return;
            }
            load(dataKey, lockKey(dataKey), revision, owner(), codec, loader, productId, "refresh");
            refreshCount("completed");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            refreshCount("interrupted");
        } catch (RuntimeException failure) {
            // Do not extend stale TTL or replace the last good payload when refresh fails.
            refreshCount("failed");
        } finally {
            if (acquired) {
                release(lock, productId);
            }
        }
    }

    private <T> CachedValue<T> reusable(
            String key, String revision, Codec<T> codec, String productId) {
        if (System.nanoTime() < retryRedisAfter) {
            return null;
        }
        String encoded;
        try {
            encoded = redis.execute(READ, List.of(generationKey, key), revision);
        } catch (RuntimeException failure) {
            unavailable(productId);
            return null;
        }
        if (encoded == null) {
            return null;
        }
        if (encoded.isEmpty() || (encoded.charAt(0) != 'F' && encoded.charAt(0) != 'S')) {
            count("decode_error", productId);
            return null;
        }
        try {
            return new CachedValue<>(codec.decode(encoded.substring(1)), encoded.charAt(0) == 'F');
        } catch (RuntimeException corrupt) {
            count("decode_error", productId);
            return null;
        }
    }

    private String lockKey(String dataKey) {
        return dataKey.replace(prefix + "data:", prefix + "lock:");
    }

    private String owner() {
        // This hash field format is pinned to Redisson 4.8 and covered by real Redis tests.
        return locks.getId() + ":" + Thread.currentThread().threadId();
    }

    private CatalogCacheUnavailable unavailableResponse() {
        count("unavailable", null);
        return new CatalogCacheUnavailable();
    }

    private void refreshCount(String result) {
        metrics.counter("miroir.catalog.cache.refresh", "result", result).increment();
    }

    @Override
    public void close() {
        refreshExecutor.shutdownNow();
        try {
            refreshExecutor.awaitTermination(1, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private <T> T load(
            String dataKey, String lockKey, String revision, String owner,
            Codec<T> codec, Supplier<T> loader, String productId,
            String reason) {
        metrics.counter("miroir.catalog.cache.loads", "resource", productId == null ? "catalog" : "product",
                "reason", reason).increment();
        T result = loader.get();
        String encoded = codec.encode(result);
        boolean admitted = productId == null || hotProducts.isHot(productId);
        int limit = productId == null ? MAX_BYTES : productMaxBytes;
        if (!admitted) count("not_admitted", productId);
        else if (encoded.getBytes(StandardCharsets.UTF_8).length > limit) count("oversized", productId);
        else if (owner != null) publish(dataKey, lockKey, revision, owner, encoded, productId);
        return result;
    }

    private void lockCount(String result) {
        metrics.counter("miroir.catalog.cache.lock.requests", "result", result).increment();
    }

    private void release(RLock lock, String productId) {
        try {
            lock.unlock();
        } catch (IllegalMonitorStateException expired) {
            // An expired owner must not unlock the next owner's lease.
            lockCount("expired");
        } catch (RuntimeException failure) {
            unavailable(productId);
            lockCount("release_error");
        }
    }

    public void invalidate() {
        pendingInvalidation.set(true);
        revision(null);
        metrics.counter("miroir.catalog.cache.invalidations").increment();
    }

    @Override
    public boolean invalidateNow() {
        pendingInvalidation.set(true);
        if (System.nanoTime() < retryRedisAfter) {
            return false;
        }
        try {
            redis.opsForValue().set(generationKey, UUID.randomUUID().toString());
            pendingInvalidation.set(false);
            metrics.counter("miroir.catalog.cache.invalidations").increment();
            return true;
        } catch (RuntimeException unavailable) {
            pendingInvalidation.set(true);
            unavailable(null);
            return false;
        }
    }

    private String revision(String productId) {
        if (System.nanoTime() < retryRedisAfter) return null;
        try {
            if (pendingInvalidation.getAndSet(false)) {
                try {
                    redis.opsForValue().set(generationKey, UUID.randomUUID().toString());
                } catch (RuntimeException failed) {
                    pendingInvalidation.set(true);
                    throw failed;
                }
            }
            String value = redis.opsForValue().get(generationKey);
            if (value == null) {
                // Random epochs prevent old payload reuse after eviction or Redis restart.
                redis.opsForValue().setIfAbsent(generationKey, UUID.randomUUID().toString());
                value = redis.opsForValue().get(generationKey);
            }
            return value;
        } catch (RuntimeException unavailable) {
            unavailable(productId);
            return null;
        }
    }

    private void publish(String key, String lockKey, String revision, String owner, String value, String productId) {
        if (System.nanoTime() < retryRedisAfter) return;
        try {
            long jitter = ThreadLocalRandom.current().nextLong(Math.max(1, ttl.toMillis() / 10));
            Long result = redis.execute(PUBLISH, List.of(lockKey, generationKey, key),
                    owner, revision, value, Long.toString(ttl.toMillis() + jitter),
                    Long.toString(ttl.toMillis() + jitter + staleWindow.toMillis()));
            if (!Long.valueOf(1).equals(result)) lockCount("lost");
        } catch (RuntimeException unavailable) {
            unavailable(productId);
        }
    }

    private void unavailable(String productId) {
        retryRedisAfter = System.nanoTime() + Duration.ofSeconds(1).toNanos();
        count("redis_error", productId);
    }

    private void count(String result, String productId) {
        metrics.counter("miroir.catalog.cache.requests", "result", result).increment();
        if (productId != null)
            metrics.counter("miroir.catalog.product.cache.requests", "result", result).increment();
    }

    private static String hash(String key) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
