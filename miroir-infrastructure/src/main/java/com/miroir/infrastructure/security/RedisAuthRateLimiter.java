package com.miroir.infrastructure.security;

import com.miroir.application.shared.AuthRateLimiter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

public final class RedisAuthRateLimiter implements AuthRateLimiter {
    public record Policy(int globalCapacity, Duration globalPeriod, int subjectCapacity, Duration subjectPeriod) {
        public Policy {
            if (globalCapacity < 0 || subjectCapacity < 1 || globalPeriod.toMillis() < 1
                    || subjectPeriod.toMillis() < 1 || globalPeriod.compareTo(Duration.ofDays(1)) > 0
                    || subjectPeriod.compareTo(Duration.ofDays(1)) > 0) {
                throw new IllegalArgumentException("Invalid authentication rate-limit policy");
            }
        }

        public static Policy subjectOnly(int capacity, Duration period) {
            return new Policy(0, period, capacity, period);
        }
    }

    // Configured buckets are checked and consumed together. Redis time avoids JVM clock skew.
    // Rejected requests do not spend the other bucket or extend its lifetime.
    private static final DefaultRedisScript<Long> ADMIT = new DefaultRedisScript<>("""
        local time = redis.call('TIME')
        local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
        local tokens = {}
        local retry = 0
        for i = 1, #KEYS do
            local capacity = tonumber(ARGV[(i-1)*2+1])
            local period = tonumber(ARGV[(i-1)*2+2])
            local stored = redis.call('HMGET', KEYS[i], 'tokens', 'at')
            local available = capacity
            if stored[1] and stored[2] then
                available = math.min(capacity, tonumber(stored[1]) + math.max(0, now-tonumber(stored[2])) * capacity / period)
            end
            tokens[i] = available
            if available < 1 then
                retry = math.max(retry, math.ceil((1-available) * period / capacity))
            end
        end
        if retry > 0 then return retry end
        for i = 1, #KEYS do
            redis.call('HSET', KEYS[i], 'tokens', tokens[i]-1, 'at', now)
            redis.call('PEXPIRE', KEYS[i], math.ceil(tonumber(ARGV[(i-1)*2+2])))
        end
        return 0
        """, Long.class);

    private final StringRedisTemplate redis;
    private final String prefix;
    private final byte[] secret;
    private final Map<Action, Policy> policies;
    private final MeterRegistry metrics;

    public RedisAuthRateLimiter(StringRedisTemplate redis, String prefix, String secret,
            Map<Action, Policy> policies, MeterRegistry metrics) {
        if (secret == null || secret.isBlank()) throw new IllegalArgumentException("Rate-limit key secret is required");
        this.redis = redis;
        this.prefix = prefix;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.policies = Map.copyOf(policies);
        this.metrics = metrics;
        for (Action action : Action.values()) {
            if (!this.policies.containsKey(action)) throw new IllegalArgumentException("Missing policy: " + action);
        }
    }

    private String digest(String subject) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(subject.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException error) {
            throw new IllegalStateException(error);
        }
    }

    @Override
    public Decision acquire(Action action, String subject) {
        Policy policy = policies.get(action);
        String scope = prefix + ":{" + action.name().toLowerCase(java.util.Locale.ROOT) + "}:";
        try {
            List<String> keys;
            Object[] arguments;
            if (policy.globalCapacity() == 0) {
                keys = List.of(scope + digest(subject));
                arguments = new Object[] {
                    String.valueOf(policy.subjectCapacity()),
                    String.valueOf(policy.subjectPeriod().toMillis())
                };
            } else {
                keys = List.of(scope + "global", scope + digest(subject));
                arguments = new Object[] {
                    String.valueOf(policy.globalCapacity()),
                    String.valueOf(policy.globalPeriod().toMillis()),
                    String.valueOf(policy.subjectCapacity()),
                    String.valueOf(policy.subjectPeriod().toMillis())
                };
            }
            Long retryMs = redis.execute(ADMIT, keys, arguments);
            if (retryMs == null || retryMs < 0) throw new IllegalStateException("Invalid Redis admission result");
            boolean allowed = retryMs == 0;
            metrics.counter("miroir.auth.admission", "action", action.name(), "outcome", allowed ? "allowed" : "rejected").increment();
            return new Decision(allowed, allowed ? 0 : Math.max(1, (retryMs + 999) / 1000));
        } catch (RuntimeException error) {
            metrics.counter("miroir.auth.admission", "action", action.name(), "outcome", "unavailable").increment();
            throw new Unavailable();
        }
    }
}
