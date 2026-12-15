package com.miroir.config;

import com.miroir.application.catalog.CatalogCacheInvalidator;
import com.miroir.application.catalog.CatalogCacheOutboxPort;
import com.miroir.application.catalog.CatalogReadCache;
import com.miroir.application.catalog.usecase.ProcessCatalogCacheOutboxUseCase;
import com.miroir.infrastructure.catalog.cache.CatalogCacheInvalidationListener;
import com.miroir.infrastructure.catalog.cache.MongoCatalogCacheOutbox;
import com.miroir.infrastructure.catalog.cache.RedisCatalogReadCache;
import com.miroir.infrastructure.catalog.cache.HotProductAdmission;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.SocketOptions;
import io.lettuce.core.resource.DefaultClientResources;
import io.micrometer.core.instrument.MeterRegistry;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Clock;
import java.time.Duration;

@Configuration
public class CatalogCacheConfig {
    @Bean
    @ConditionalOnProperty(name = "CATALOG_CACHE_ENABLED", havingValue = "false", matchIfMissing = true)
    CatalogReadCache noCatalogCache() {
        return CatalogReadCache.disabled();
    }

    @Bean
    @ConditionalOnProperty(name = "CATALOG_CACHE_ENABLED", havingValue = "false", matchIfMissing = true)
    CatalogCacheOutboxPort noCatalogCacheOutbox() {
        return CatalogCacheOutboxPort.disabled();
    }

    @Bean
    @ConditionalOnProperty(name = "CATALOG_CACHE_ENABLED", havingValue = "false", matchIfMissing = true)
    ProcessCatalogCacheOutboxUseCase noCatalogCacheOutboxProcessor() {
        return new ProcessCatalogCacheOutboxUseCase(
                CatalogCacheOutboxPort.disabled(),
                CatalogCacheInvalidator.noop(),
                Clock.systemUTC());
    }

    @Configuration
    @ConditionalOnProperty(name = "CATALOG_CACHE_ENABLED", havingValue = "true")
    static class RedisCache {
        @Bean(destroyMethod = "shutdown")
        DefaultClientResources catalogRedisResources() {
            return DefaultClientResources.builder().ioThreadPoolSize(2).computationThreadPoolSize(2).build();
        }

        @Bean
        LettuceConnectionFactory catalogRedisConnectionFactory(
                Environment env, DefaultClientResources catalogRedisResources) {
            var server = new RedisStandaloneConfiguration(
                    env.getProperty("CATALOG_REDIS_HOST", "127.0.0.1"),
                    env.getProperty("CATALOG_REDIS_PORT", Integer.class, 6380));
            String password = env.getProperty("CATALOG_REDIS_PASSWORD", "");
            if (!password.isBlank()) server.setPassword(password);
            server.setDatabase(env.getProperty("CATALOG_REDIS_DATABASE", Integer.class, 0));
            var client = LettuceClientConfiguration.builder()
                    .clientResources(catalogRedisResources)
                    .commandTimeout(Duration.ofMillis(250))
                    .shutdownTimeout(Duration.ofMillis(100))
                    .clientOptions(ClientOptions.builder()
                            .socketOptions(SocketOptions.builder()
                                    .connectTimeout(Duration.ofMillis(250)).build())
                            .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
                            .requestQueueSize(256)
                            .build())
                    .build();
            return new LettuceConnectionFactory(server, client);
        }

        @Bean(destroyMethod = "shutdown")
        RedissonClient catalogRedissonClient(Environment env) {
            Config config = new Config();
            config.setThreads(2);
            config.setNettyThreads(2);
            // Allow startup during Redis outage; cache-enabled reads fail with 503 rather than flood MongoDB.
            config.setLazyInitialization(true);
            var server = config.useSingleServer()
                    .setAddress("redis://" + env.getProperty("CATALOG_REDIS_HOST", "127.0.0.1")
                            + ":" + env.getProperty("CATALOG_REDIS_PORT", "6380"))
                    .setDatabase(env.getProperty("CATALOG_REDIS_DATABASE", Integer.class, 0))
                    .setConnectTimeout(250)
                    .setTimeout(250)
                    .setRetryAttempts(0)
                    .setConnectionMinimumIdleSize(1)
                    .setConnectionPoolSize(8)
                    .setSubscriptionConnectionMinimumIdleSize(1)
                    .setSubscriptionConnectionPoolSize(4);
            String password = env.getProperty("CATALOG_REDIS_PASSWORD", "");
            if (!password.isBlank()) {
                server.setPassword(password);
            }
            return Redisson.create(config);
        }

        @Bean
        RedisCatalogReadCache catalogReadCache(
                LettuceConnectionFactory catalogRedisConnectionFactory,
                RedissonClient catalogRedissonClient,
                MeterRegistry metrics, Environment env) {
            return new RedisCatalogReadCache(
                    new StringRedisTemplate(catalogRedisConnectionFactory), catalogRedissonClient, metrics,
                    Duration.ofSeconds(env.getProperty("CATALOG_CACHE_TTL_SECONDS", Long.class, 30L)),
                    "miroir:catalog:" + env.getRequiredProperty("MONGODB_DB_NAME"),
                    new HotProductAdmission(
                            env.getProperty("CATALOG_PRODUCT_HOT_THRESHOLD", Integer.class, 3),
                            Duration.ofSeconds(env.getProperty("CATALOG_PRODUCT_HOT_WINDOW_SECONDS", Long.class, 60L)),
                            env.getProperty("CATALOG_PRODUCT_HOT_MAX_TRACKED", Long.class, 10_000L)),
                    env.getProperty("CATALOG_PRODUCT_CACHE_MAX_BYTES", Integer.class, 64 * 1024),
                    Duration.ofMillis(env.getProperty("CATALOG_CACHE_LOCK_LEASE_MS", Long.class, 10_000L)),
                    Duration.ofMillis(env.getProperty("CATALOG_CACHE_LOCK_WAIT_MS", Long.class, 2_000L)),
                    Duration.ofSeconds(env.getProperty("CATALOG_CACHE_STALE_SECONDS", Long.class, 60L)),
                    env.getProperty("CATALOG_CACHE_REFRESH_THREADS", Integer.class, 2),
                    env.getProperty("CATALOG_CACHE_REFRESH_QUEUE_CAPACITY", Integer.class, 32));
        }

        @Bean
        CatalogCacheInvalidationListener catalogCacheInvalidationListener(
                RedisCatalogReadCache cache, Environment env) {
            return new CatalogCacheInvalidationListener(
                    env.getRequiredProperty("MONGODB_DB_NAME"), cache::invalidate);
        }

        @Bean
        CatalogCacheOutboxPort catalogCacheOutbox(
                MongoTemplate mongo, MeterRegistry metrics, Environment env) {
            if (!env.getProperty("CATALOG_CACHE_OUTBOX_ENABLED", Boolean.class, true)) {
                return CatalogCacheOutboxPort.disabled();
            }
            return new MongoCatalogCacheOutbox(mongo, metrics);
        }

        @Bean
        ProcessCatalogCacheOutboxUseCase processCatalogCacheOutboxUseCase(
                CatalogCacheOutboxPort outbox, RedisCatalogReadCache cache, Environment env) {
            return new ProcessCatalogCacheOutboxUseCase(
                    outbox,
                    cache,
                    Clock.systemUTC(),
                    env.getProperty("CATALOG_OUTBOX_BATCH_SIZE", Integer.class, 100),
                    Duration.ofSeconds(
                            env.getProperty("CATALOG_OUTBOX_LEASE_SECONDS", Long.class, 60L)),
                    env.getProperty("CATALOG_OUTBOX_MAX_BATCHES_PER_RUN", Integer.class, 10));
        }
    }
}
