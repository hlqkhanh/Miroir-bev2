package com.miroir.infrastructure.styling;

import com.miroir.application.styling.AiFailure;
import com.miroir.infrastructure.http.JdkHttpAdapter;
import com.miroir.infrastructure.json.JacksonJsonAdapter;
import com.miroir.infrastructure.resilience.AiCircuitBreakers;
import com.sun.net.httpserver.HttpServer;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class AiCircuitHttpIntegrationTest {
    private AiCircuitBreakers circuits() {
        var configs = new EnumMap<AiCircuitBreakers.Operation, CircuitBreakerConfig>(AiCircuitBreakers.Operation.class);
        for (var op : AiCircuitBreakers.Operation.values()) {
            configs.put(op, AiCircuitBreakers.defaultConfig(op)
                    .minimumNumberOfCalls(2)
                    .waitDurationInOpenState(Duration.ofMillis(80))
                    .permittedNumberOfCallsInHalfOpenState(2).build());
        }
        return new AiCircuitBreakers(configs, null, true);
    }

    @Test
    void actualHttpErrorsOpenTheCircuitAndActualSuccessfulProbesRecover() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicInteger status = new AtomicInteger(503);
        AtomicInteger calls = new AtomicInteger();
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            assertEquals("POST", exchange.getRequestMethod());
            exchange.getRequestBody().readAllBytes();
            byte[] body = (status.get() == 200
                    ? "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"fixture-ok\"}]}}]}"
                    : "{\"error\":{\"message\":\"fixture unavailable\"}}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status.get(), body.length);
            exchange.getResponseBody().write(body); exchange.close();
        });
        server.start();
        try {
            var json = new JacksonJsonAdapter();
            var ai = new GenerativeAiAdapter(new JdkHttpAdapter(json), json, Map.of(
                    "GEMINI_API_KEY", "fixture-key", "GEMINI_BASE_URL", "http://127.0.0.1:" + server.getAddress().getPort()), circuits());
            for (int i = 0; i < 2; i++) assertThrows(com.miroir.application.shared.ProviderException.class,
                    () -> ai.generate("fixture", false, 1));
            assertEquals("GEMINI_CIRCUIT_OPEN", assertThrows(AiFailure.class, () -> ai.generate("fixture", false, 1)).code());
            assertEquals(2, calls.get());
            status.set(200); Thread.sleep(120);
            assertEquals("fixture-ok", ai.generate("fixture", false, 1));
            assertEquals("fixture-ok", ai.generate("fixture", false, 1));
            assertEquals("fixture-ok", ai.generate("fixture", false, 1));
            assertEquals(5, calls.get());
        } finally { server.stop(0); }
    }

    @Test
    void realHttpTimeoutsCountAsFailuresAndFurtherCallsDoNotReachTheServer() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicInteger calls = new AtomicInteger();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            server.setExecutor(executor);
            server.createContext("/", exchange -> {
                calls.incrementAndGet();
                try { Thread.sleep(1400); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                exchange.close();
            });
            server.start();
            try {
                var json = new JacksonJsonAdapter();
                var configs = new EnumMap<AiCircuitBreakers.Operation, CircuitBreakerConfig>(AiCircuitBreakers.Operation.class);
                for (var op : AiCircuitBreakers.Operation.values()) configs.put(op,
                        AiCircuitBreakers.defaultConfig(op).minimumNumberOfCalls(2).build());
                var ai = new GenerativeAiAdapter(new JdkHttpAdapter(json), json, Map.of(
                        "GEMINI_API_KEY", "fixture-key", "GEMINI_BASE_URL", "http://127.0.0.1:" + server.getAddress().getPort()),
                        new AiCircuitBreakers(configs, null, true));
                for (int i = 0; i < 2; i++) {
                    var error = assertThrows(com.miroir.application.shared.ApiFailure.class, () -> ai.generate("fixture", false, 1));
                    assertEquals(504, error.status());
                }
                assertEquals("GEMINI_CIRCUIT_OPEN", assertThrows(AiFailure.class, () -> ai.generate("fixture", false, 1)).code());
                assertEquals(2, calls.get());
            } finally { server.stop(0); }
        }
    }
}
