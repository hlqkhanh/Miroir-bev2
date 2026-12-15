package com.miroir.infrastructure.resilience;

import com.miroir.application.shared.ApiFailure;
import com.miroir.application.shared.ProviderException;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static com.miroir.infrastructure.resilience.AiCircuitBreakers.Operation.*;
import static org.junit.jupiter.api.Assertions.*;

class AiCircuitBreakersTest {
    private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();

    private AiCircuitBreakers circuits(Duration wait, Duration slow, boolean enabled) {
        var configs = new EnumMap<AiCircuitBreakers.Operation, CircuitBreakerConfig>(AiCircuitBreakers.Operation.class);
        for (var operation : AiCircuitBreakers.Operation.values()) {
            configs.put(operation, AiCircuitBreakers.defaultConfig(operation)
                    .minimumNumberOfCalls(2)
                    .waitDurationInOpenState(wait)
                    .slowCallDurationThreshold(slow)
                    .permittedNumberOfCallsInHalfOpenState(2)
                    .build());
        }
        return new AiCircuitBreakers(configs, metrics, enabled);
    }

    private ApiFailure failure() {
        return new ApiFailure(504, "fixture timeout");
    }

    @Test
    void opensOnlyFailingOperationAndPublishesBoundedMetrics() {
        var circuits = circuits(Duration.ofSeconds(30), Duration.ofSeconds(5), true);
        AtomicInteger calls = new AtomicInteger();
        for (int i = 0; i < 2; i++) assertThrows(ApiFailure.class, () -> circuits.execute(GEMINI_GENERATION, () -> {
            calls.incrementAndGet(); throw failure();
        }));
        for (int i = 0; i < 10; i++) assertThrows(AiCircuitBreakers.Open.class,
                () -> circuits.execute(GEMINI_GENERATION, calls::incrementAndGet));
        assertEquals(2, calls.get());
        assertEquals("ok", circuits.execute(GEMINI_EMBEDDING, () -> "ok"));
        assertEquals("ok", circuits.execute(PIAPI_CREATE, () -> "ok"));
        assertEquals("ok", circuits.execute(PIAPI_STATUS, () -> "ok"));
        assertEquals(1, metrics.get("resilience4j.circuitbreaker.state")
                .tags("name", "gemini_generation", "state", "open").gauge().value());
        assertEquals(10, metrics.get("resilience4j.circuitbreaker.not.permitted.calls")
                .tag("name", "gemini_generation").counter().count());
    }

    @Test
    void ignoresUserErrorsQuotaAndProgrammingErrorsInsteadOfOpeningTheCircuit() {
        var circuits = circuits(Duration.ofSeconds(30), Duration.ofSeconds(5), true);
        for (int status : new int[] {400, 401, 403, 404, 409, 422, 429}) {
            for (int i = 0; i < 3; i++) {
                assertThrows(ProviderException.class, () -> circuits.execute(PIAPI_CREATE, () -> {
                    throw new ProviderException(status, Map.of());
                }));
            }
        }
        for (int i = 0; i < 3; i++) assertThrows(IllegalArgumentException.class,
                () -> circuits.execute(PIAPI_CREATE, () -> { throw new IllegalArgumentException("fixture bug"); }));
        assertEquals("ok", circuits.execute(PIAPI_CREATE, () -> "ok"));
    }

    @Test
    void halfOpenProbesRecoverOrReopenAfterFailures() throws Exception {
        var circuits = circuits(Duration.ofMillis(80), Duration.ofSeconds(5), true);
        for (int i = 0; i < 2; i++) assertThrows(ApiFailure.class,
                () -> circuits.execute(GEMINI_EMBEDDING, () -> { throw failure(); }));
        Thread.sleep(120);
        assertEquals("probe1", circuits.execute(GEMINI_EMBEDDING, () -> "probe1"));
        assertEquals(1, metrics.get("resilience4j.circuitbreaker.state")
                .tags("name", "gemini_embedding", "state", "half_open").gauge().value());
        assertEquals("probe2", circuits.execute(GEMINI_EMBEDDING, () -> "probe2"));
        assertEquals(1, metrics.get("resilience4j.circuitbreaker.state")
                .tags("name", "gemini_embedding", "state", "closed").gauge().value());
        for (int i = 0; i < 2; i++) assertThrows(ApiFailure.class,
                () -> circuits.execute(PIAPI_STATUS, () -> { throw failure(); }));
        Thread.sleep(120);
        for (int i = 0; i < 2; i++) assertThrows(ApiFailure.class,
                () -> circuits.execute(PIAPI_STATUS, () -> { throw failure(); }));
        assertEquals(1, metrics.get("resilience4j.circuitbreaker.state")
                .tags("name", "piapi_status", "state", "open").gauge().value());
    }

    @Test
    void slowSuccessfulCallsCanOpenButDisabledModeKeepsCalling() throws Exception {
        var circuits = circuits(Duration.ofSeconds(30), Duration.ofMillis(1), true);
        for (int i = 0; i < 2; i++) circuits.execute(GEMINI_GENERATION, () -> {
            try { Thread.sleep(10); } catch (InterruptedException e) { throw new AssertionError(e); }
            return "ok";
        });
        assertThrows(AiCircuitBreakers.Open.class, () -> circuits.execute(GEMINI_GENERATION, () -> "blocked"));
        var disabled = circuits(Duration.ofSeconds(30), Duration.ofSeconds(5), false);
        for (int i = 0; i < 5; i++) assertThrows(ApiFailure.class,
                () -> disabled.execute(PIAPI_CREATE, () -> { throw failure(); }));
        assertEquals("ok", disabled.execute(PIAPI_CREATE, () -> "ok"));
    }

    @Test
    void independentProcessesDoNotShareCircuitState() {
        var first = circuits(Duration.ofSeconds(30), Duration.ofSeconds(5), true);
        var second = AiCircuitBreakers.defaults();
        for (int i = 0; i < 2; i++) assertThrows(ApiFailure.class,
                () -> first.execute(GEMINI_GENERATION, () -> { throw failure(); }));
        assertEquals("ok", second.execute(GEMINI_GENERATION, () -> "ok"));
        assertThrows(AiCircuitBreakers.Open.class, () -> first.execute(GEMINI_GENERATION, () -> "blocked"));
    }

    @Test
    void halfOpenRejectsExtraConcurrentProbes() throws Exception {
        var circuits = circuits(Duration.ofMillis(80), Duration.ofSeconds(5), true);
        for (int i = 0; i < 2; i++) assertThrows(ApiFailure.class,
                () -> circuits.execute(PIAPI_CREATE, () -> { throw failure(); }));
        Thread.sleep(120);
        var entered = new CountDownLatch(2);
        var release = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var a = executor.submit(() -> probe(circuits, entered, release));
            var b = executor.submit(() -> probe(circuits, entered, release));
            try {
                assertTrue(entered.await(3, TimeUnit.SECONDS));
                assertThrows(AiCircuitBreakers.Open.class, () -> circuits.execute(PIAPI_CREATE, () -> "extra"));
            } finally { release.countDown(); }
            assertEquals("ok", a.get(3, TimeUnit.SECONDS));
            assertEquals("ok", b.get(3, TimeUnit.SECONDS));
        }
    }

    private String probe(AiCircuitBreakers circuits, CountDownLatch entered, CountDownLatch release) {
        return circuits.execute(PIAPI_CREATE, () -> {
            entered.countDown();
            try { release.await(3, TimeUnit.SECONDS); } catch (InterruptedException e) { throw new AssertionError(e); }
            return "ok";
        });
    }
}
