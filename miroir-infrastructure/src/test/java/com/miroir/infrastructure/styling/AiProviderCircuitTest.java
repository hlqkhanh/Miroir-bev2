package com.miroir.infrastructure.styling;

import com.miroir.application.shared.*;
import com.miroir.application.styling.AiFailure;
import com.miroir.application.styling.TryOnFailure;
import com.miroir.infrastructure.json.JacksonJsonAdapter;
import com.miroir.infrastructure.resilience.AiCircuitBreakers;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static com.miroir.domain.shared.Values.*;
import static org.junit.jupiter.api.Assertions.*;

class AiProviderCircuitTest {
    private AiCircuitBreakers circuits() {
        var configs = new EnumMap<AiCircuitBreakers.Operation, CircuitBreakerConfig>(AiCircuitBreakers.Operation.class);
        for (var op : AiCircuitBreakers.Operation.values()) {
            configs.put(op, AiCircuitBreakers.defaultConfig(op).minimumNumberOfCalls(2).build());
        }
        return new AiCircuitBreakers(configs, null, true);
    }

    private Map<String, String> settings() {
        return new HashMap<>(Map.of(
                "GEMINI_API_KEY", "fixture-only",
                "GEMINI_RETRY_COUNT", "5",
                "GEMINI_EMBEDDING_RETRY_COUNT", "5",
                "GEMINI_EMBEDDING_MIN_INTERVAL_MS", "0",
                "GEMINI_RETRY_BASE_DELAY_MS", "100"));
    }

    @Test
    void generationBreakerCountsAttemptsBeforeRetryMappingAndIsSharedWithGenerate() {
        AtomicInteger generation = new AtomicInteger();
        HttpPort http = (method, url, headers, body, timeout) -> {
            if (url.contains(":embedContent")) return m("embedding", m("values", List.of(.1, .2)));
            generation.incrementAndGet();
            throw new ProviderException(503, m("message", "fixture failure"));
        };
        var ai = new GenerativeAiAdapter(http, new JacksonJsonAdapter(), settings(), circuits());
        var error = assertThrows(AiFailure.class, () -> ai.recommend(m()));
        assertEquals("GEMINI_CIRCUIT_OPEN", error.code());
        assertEquals(503, error.status()); assertTrue(error.retryable());
        assertEquals(2, generation.get(), "Retries must stop when the circuit opens");
        assertEquals("GEMINI_CIRCUIT_OPEN", assertThrows(AiFailure.class,
                () -> ai.generate("fixture prompt", true, 1)).code());
        assertEquals(2, generation.get());
        assertEquals(List.of(.1, .2), ai.embed("fixture text"));
    }

    @Test
    void embeddingOpenSkipsPacingAndDoesNotDisableGeneration() {
        AtomicInteger embedding = new AtomicInteger();
        HttpPort http = (method, url, headers, body, timeout) -> {
            if (url.contains(":embedContent")) {
                embedding.incrementAndGet();
                throw new ApiFailure(504, "fixture timeout");
            }
            return m("candidates", List.of(m("content", m("parts", List.of(m("text", "ok"))))));
        };
        var settings = settings();
        var ai = new GenerativeAiAdapter(http, new JacksonJsonAdapter(), settings, circuits());
        assertEquals("GEMINI_CIRCUIT_OPEN", assertThrows(AiFailure.class, () -> ai.embed("fixture")).code());
        settings.put("GEMINI_EMBEDDING_MIN_INTERVAL_MS", "10000");
        long started = System.nanoTime();
        assertThrows(AiFailure.class, () -> ai.embed("fixture"));
        assertTrue((System.nanoTime() - started) / 1_000_000 < 500, "Open circuit must not wait for embedding pacing");
        assertEquals(2, embedding.get());
        assertEquals("ok", ai.generate("fixture", false, 1));
    }

    @Test
    void piapiCreateOpenDoesNotCallProviderAgainAndStatusRemainsAvailable() {
        AtomicInteger creates = new AtomicInteger();
        HttpPort http = (method, url, headers, body, timeout) -> {
            if (method.equals("POST")) {
                creates.incrementAndGet(); throw new ApiFailure(502, "fixture connection failure");
            }
            return m("data", m("task_id", "existing-task", "status", "completed"));
        };
        var adapter = piapi(http);
        assertThrows(TryOnFailure.class, () -> adapter.create("dress", 1, m()));
        assertEquals(2, creates.get(), "Retain existing bounded retry policy; add no new POST retries");
        var open = assertThrows(TryOnFailure.class, () -> adapter.create("dress", 1, m()));
        assertEquals(503, open.status()); assertEquals("PIAPI_CIRCUIT_OPEN", open.code());
        assertEquals(2, creates.get());
        assertEquals("completed", at(adapter.status("existing-task"), "data.status"));
    }

    @Test
    void piapiStatusFailureAndOpenPreservePendingWithoutCreatingOrFailingTasks() {
        AtomicInteger polls = new AtomicInteger();
        HttpPort http = (method, url, headers, body, timeout) -> {
            if (method.equals("GET")) {
                polls.incrementAndGet(); throw new ApiFailure(504, "fixture timeout");
            }
            return m("data", m("task_id", "created-task", "status", "pending"));
        };
        var adapter = piapi(http);
        assertEquals("pending", at(adapter.status("existing-task"), "data.status"));
        assertEquals(2, polls.get());
        assertEquals("existing-task", at(adapter.status("existing-task"), "data.task_id"));
        assertEquals(2, polls.get());
        assertEquals("created-task", at(adapter.create("dress", 1, m()), "data.task_id"));
    }

    @Test
    void providerQuotaAndTaskOwnershipErrorsKeepTheirExistingContracts() {
        AtomicInteger calls = new AtomicInteger();
        var quota = piapi((method, url, headers, body, timeout) -> {
            calls.incrementAndGet(); throw new ProviderException(429, m("message", "fixture quota"));
        });
        for (int i = 0; i < 5; i++) {
            assertEquals(429, assertThrows(TryOnFailure.class, () -> quota.create("dress", 1, m())).status());
        }
        assertEquals(5, calls.get());
        var ownership = piapi((method, url, headers, body, timeout) -> {
            throw new ProviderException(403, m("message", "task does not belong to the current account"));
        });
        assertEquals("TRYON_ACCOUNT_CHANGED", assertThrows(TryOnFailure.class, () -> ownership.status("task")).code());
    }

    @Test
    void asynchronousFailedTaskIsNotTurnedIntoPendingOrCountedAsTransportFailure() {
        var adapter = piapi((method, url, headers, body, timeout) ->
                m("data", m("task_id", "failed-task", "status", "failed", "error", m("code", 10000))));
        for (int i = 0; i < 5; i++) {
            assertEquals("failed", at(adapter.status("failed-task"), "data.status"));
        }
    }

    private TryOnHttpAdapter piapi(HttpPort http) {
        return new TryOnHttpAdapter(http, null, "piapi", "fixture-key", null,
                "http://provider.invalid", "http://unused.invalid", circuits());
    }
}
