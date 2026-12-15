package com.miroir.controller.shared;

import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;

@Component
public final class RequestRateLimits {
    private record Bucket(long resetAt, int count) {}

    private final ConcurrentHashMap<String, ConcurrentHashMap<String, Bucket>> scopes =
            new ConcurrentHashMap<>();

    public static final class Rejected extends RuntimeException {
        private final long retry;

        public Rejected(String message, long retry) {
            super(message);
            this.retry = retry;
        }

        public long retry() {
            return retry;
        }
    }

    public void check(String scope, String key, int limit, long windowMs) {
        var buckets = scopes.computeIfAbsent(scope, k -> new ConcurrentHashMap<>());
        long now = System.currentTimeMillis();
        buckets.entrySet().removeIf(e -> e.getValue().resetAt() <= now);
        boolean deletion = "owner-delete".equals(scope);
        String message =
                deletion
                        ? "Too many verification attempts. Please try again later."
                        : "Too many chat requests. Please try again shortly.";
        if (deletion && !buckets.containsKey(key) && buckets.size() >= 10000)
            throw new Rejected(message, Math.max(1, (long) Math.ceil(windowMs / 1000d)));
        buckets.compute(
                key,
                (k, current) -> {
                    if (current == null || current.resetAt() <= now)
                        return new Bucket(now + windowMs, 1);
                    if (current.count() >= limit)
                        throw new Rejected(
                                message,
                                Math.max(1, (long) Math.ceil((current.resetAt() - now) / 1000d)));
                    return new Bucket(current.resetAt(), current.count() + 1);
                });
    }
}
