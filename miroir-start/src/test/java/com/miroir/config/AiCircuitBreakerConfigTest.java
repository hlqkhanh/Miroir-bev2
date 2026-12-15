package com.miroir.config;

import com.miroir.application.shared.ApiFailure;
import com.miroir.infrastructure.resilience.AiCircuitBreakers;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AiCircuitBreakerConfigTest {
    @Test
    void defaultWiringRegistersAllOperationsAndAllowsOverridesWithoutBuilderConflicts() {
        var env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("fixture", Map.of(
                "AI_CIRCUIT_MIN_CALLS", "2", "AI_CIRCUIT_OPEN_SECONDS", "10",
                "AI_CIRCUIT_GEMINI_GENERATION_SLOW_MS", "3000")));
        var metrics = new SimpleMeterRegistry();
        var circuits = new AiCircuitBreakerConfig().aiCircuitBreakers(env, metrics);
        for (var operation : AiCircuitBreakers.Operation.values()) {
            assertEquals("ok", circuits.execute(operation, () -> "ok"));
            assertEquals(1, metrics.get("resilience4j.circuitbreaker.state")
                    .tags("name", operation.circuitName(), "state", "closed").gauge().value());
        }
    }

    @Test
    void operationalSwitchDisablesBreakersWithoutChangingCalls() {
        var env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("fixture", Map.of(
                "AI_CIRCUIT_ENABLED", "false", "AI_CIRCUIT_MIN_CALLS", "1")));
        var circuits = new AiCircuitBreakerConfig().aiCircuitBreakers(env, new SimpleMeterRegistry());
        for (int i = 0; i < 4; i++) assertThrows(ApiFailure.class,
                () -> circuits.execute(AiCircuitBreakers.Operation.PIAPI_STATUS, () -> {
                    throw new ApiFailure(503, "fixture failure");
                }));
        assertEquals("ok", circuits.execute(AiCircuitBreakers.Operation.PIAPI_STATUS, () -> "ok"));
    }
}
