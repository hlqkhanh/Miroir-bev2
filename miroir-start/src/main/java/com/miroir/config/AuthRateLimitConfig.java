package com.miroir.config;

import com.miroir.application.shared.AuthRateLimiter;
import com.miroir.infrastructure.security.RedisAuthRateLimiter;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.SocketOptions;
import io.lettuce.core.resource.DefaultClientResources;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.Map;

@Configuration
@ConditionalOnProperty(name = "AUTH_RATE_LIMIT_ENABLED", havingValue = "true")
public class AuthRateLimitConfig {
    @Bean(destroyMethod = "shutdown")
    DefaultClientResources authRedisResources() {
        return DefaultClientResources.builder().ioThreadPoolSize(2).computationThreadPoolSize(2).build();
    }

    @Bean
    LettuceConnectionFactory authRedisConnectionFactory(Environment env, DefaultClientResources authRedisResources) {
        var server = new RedisStandaloneConfiguration(env.getProperty("AUTH_REDIS_HOST", "127.0.0.1"),
                env.getProperty("AUTH_REDIS_PORT", Integer.class, 6381));
        String password = env.getProperty("AUTH_REDIS_PASSWORD", "");
        if (!password.isBlank()) server.setPassword(password);
        var client = LettuceClientConfiguration.builder().clientResources(authRedisResources)
                .commandTimeout(Duration.ofMillis(500)).shutdownTimeout(Duration.ofMillis(100))
                .clientOptions(ClientOptions.builder().socketOptions(SocketOptions.builder()
                        .connectTimeout(Duration.ofMillis(500)).build())
                        .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
                        .requestQueueSize(128).build()).build();
        return new LettuceConnectionFactory(server, client);
    }

    @Bean
    AuthRateLimiter authRateLimiter(LettuceConnectionFactory authRedisConnectionFactory,
            Environment env, MeterRegistry metrics) {
        return new RedisAuthRateLimiter(new StringRedisTemplate(authRedisConnectionFactory),
                "miroir:auth:" + env.getRequiredProperty("MONGODB_DB_NAME") + ":v1",
                env.getProperty("AUTH_RATE_LIMIT_KEY_SECRET", env.getRequiredProperty("JWT_SECRET")),
                Map.of(AuthRateLimiter.Action.LOGIN, RedisAuthRateLimiter.Policy.subjectOnly(
                        env.getProperty("AUTH_RATE_LOGIN_SUBJECT_CAPACITY", Integer.class, 15),
                        Duration.ofSeconds(env.getProperty("AUTH_RATE_LOGIN_SUBJECT_SECONDS", Long.class, 60L))),
                        AuthRateLimiter.Action.RESET_REQUEST, policy(env, "RESET_REQUEST", 5, 1, 3, 900),
                        AuthRateLimiter.Action.RESET_CODE, policy(env, "RESET_CODE", 10, 1, 10, 900)), metrics);
    }

    private RedisAuthRateLimiter.Policy policy(Environment env, String name,
            int global, int seconds, int subject, int subjectSeconds) {
        String key = "AUTH_RATE_" + name + "_";
        return new RedisAuthRateLimiter.Policy(env.getProperty(key + "GLOBAL_CAPACITY", Integer.class, global),
                Duration.ofSeconds(env.getProperty(key + "GLOBAL_SECONDS", Long.class, (long) seconds)),
                env.getProperty(key + "SUBJECT_CAPACITY", Integer.class, subject),
                Duration.ofSeconds(env.getProperty(key + "SUBJECT_SECONDS", Long.class, (long) subjectSeconds)));
    }
}
