package com.miroir.config;

import com.miroir.infrastructure.resilience.AiCircuitBreakers;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;

@Configuration
public class AiCircuitBreakerConfig {
    @Bean
    public AiCircuitBreakers aiCircuitBreakers(Environment env, MeterRegistry metrics) {
        Map<AiCircuitBreakers.Operation, CircuitBreakerConfig> configs =
                new EnumMap<>(AiCircuitBreakers.Operation.class);
        for (AiCircuitBreakers.Operation operation : AiCircuitBreakers.Operation.values()) {
            String prefix = "AI_CIRCUIT_" + operation.name() + "_";
            var builder = AiCircuitBreakers.defaultConfig(operation)
                    .slidingWindowSize(env.getProperty("AI_CIRCUIT_WINDOW_SECONDS", Integer.class, 60))
                    .minimumNumberOfCalls(env.getProperty("AI_CIRCUIT_MIN_CALLS", Integer.class, 10))
                    .failureRateThreshold(env.getProperty("AI_CIRCUIT_FAILURE_RATE", Float.class, 50F))
                    .slowCallRateThreshold(env.getProperty("AI_CIRCUIT_SLOW_RATE", Float.class, 50F))
                    .waitDurationInOpenState(Duration.ofSeconds(
                            env.getProperty("AI_CIRCUIT_OPEN_SECONDS", Long.class, 30L)))
                    .permittedNumberOfCallsInHalfOpenState(
                            env.getProperty("AI_CIRCUIT_HALF_OPEN_CALLS", Integer.class, 3));
            Long slowMillis = env.getProperty(prefix + "SLOW_MS", Long.class);
            if (slowMillis != null) builder.slowCallDurationThreshold(Duration.ofMillis(slowMillis));
            configs.put(operation, builder.build());
        }
        return new AiCircuitBreakers(configs, metrics,
                env.getProperty("AI_CIRCUIT_ENABLED", Boolean.class, true));
    }
}
