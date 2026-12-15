package com.miroir.infrastructure.resilience;

import com.miroir.application.shared.ApiFailure;
import com.miroir.application.shared.ProviderException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.micrometer.tagged.TaggedCircuitBreakerMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;

/** Per-process breakers for outbound AI HTTP calls; no payload, URL or user labels. */
public final class AiCircuitBreakers {
    public enum Operation {
        GEMINI_GENERATION(45),
        GEMINI_EMBEDDING(15),
        GEMINI_IMAGE_ANALYSIS(30),
        GEMINI_IMAGE_EMBEDDING(20),
        PIAPI_CREATE(45),
        PIAPI_STATUS(10);

        private final int slowSeconds;

        Operation(int slowSeconds) {
            this.slowSeconds = slowSeconds;
        }

        public String circuitName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final class Open extends RuntimeException {
        private Open(Operation operation) {
            super(operation.circuitName() + " is temporarily unavailable. Please try again shortly.");
        }
    }

    private final Map<Operation, CircuitBreaker> breakers = new EnumMap<>(Operation.class);

    public AiCircuitBreakers(
            Map<Operation, CircuitBreakerConfig> configurations,
            MeterRegistry metrics,
            boolean enabled) {
        CircuitBreakerRegistry registry = CircuitBreakerRegistry.ofDefaults();
        for (Operation operation : Operation.values()) {
            CircuitBreaker breaker = registry.circuitBreaker(
                    operation.circuitName(), java.util.Objects.requireNonNull(configurations.get(operation)));
            breaker.getEventPublisher().onStateTransition(event ->
                    LoggerFactory.getLogger(AiCircuitBreakers.class).warn(
                            "AI circuit transition circuit={} transition={}",
                            operation.circuitName(), event.getStateTransition()));
            if (!enabled) breaker.transitionToDisabledState();
            breakers.put(operation, breaker);
        }
        if (metrics != null) TaggedCircuitBreakerMetrics.ofCircuitBreakerRegistry(registry).bindTo(metrics);
    }

    public static CircuitBreakerConfig.Builder defaultConfig(Operation operation) {
        return CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.TIME_BASED)
                .slidingWindowSize(60)
                .minimumNumberOfCalls(10)
                .failureRateThreshold(50)
                .slowCallRateThreshold(50)
                .slowCallDurationThreshold(Duration.ofSeconds(operation.slowSeconds))
                .permittedNumberOfCallsInHalfOpenState(3)
                .maxWaitDurationInHalfOpenState(Duration.ofSeconds(180))
                .ignoreException(error -> !dependencyFailure(error));
    }

    private static boolean dependencyFailure(Throwable error) {
        if (Thread.currentThread().isInterrupted()) return false;
        int status = error instanceof ProviderException provider ? provider.status()
                : error instanceof ApiFailure api ? api.status() : 0;
        // Account/model quotas (429), invalid credentials and invalid inputs are not outages.
        // Unknown application bugs are not evidence of a provider outage either.
        return status == 408 || status >= 500;
    }

    public static AiCircuitBreakers defaults() {
        Map<Operation, CircuitBreakerConfig> configs = new EnumMap<>(Operation.class);
        for (Operation operation : Operation.values()) {
            configs.put(operation, defaultConfig(operation)
                    .waitDurationInOpenState(Duration.ofSeconds(30)).build());
        }
        return new AiCircuitBreakers(configs, null, true);
    }

    public <T> T execute(Operation operation, Supplier<T> request) {
        try {
            return breakers.get(operation).executeSupplier(request);
        } catch (CallNotPermittedException ignored) {
            throw new Open(operation);
        }
    }
}
