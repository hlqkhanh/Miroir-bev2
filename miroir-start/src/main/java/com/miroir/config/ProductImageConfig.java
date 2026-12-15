package com.miroir.config;

import com.miroir.application.catalog.*;
import com.miroir.application.catalog.image.*;
import com.miroir.application.shared.*;
import com.miroir.infrastructure.catalog.*;
import com.miroir.infrastructure.resilience.AiCircuitBreakers;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.time.Clock;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

@Configuration
public class ProductImageConfig {
    @Bean
    public ProductImageWork productImageWork(MongoTemplate mongo, Environment env) {
        String pipeline =
                "image-v1:"
                        + env.getProperty("PRODUCT_IMAGE_ANALYSIS_MODEL", "gemini-3.5-flash-lite")
                        + ":"
                        + env.getProperty("PRODUCT_IMAGE_EMBEDDING_MODEL", "gemini-embedding-2")
                        + ":"
                        + env.getProperty("PRODUCT_IMAGE_EMBEDDING_DIMENSIONS", "768");
        return new MongoProductImageWork(
                mongo, pipeline, env.getProperty("PRODUCT_IMAGE_AI_ENABLED", Boolean.class, true));
    }

    @Bean
    public GeminiProductImageGateway productImageGateway(
            HttpPort http, JsonPort json, AiCircuitBreakers circuits, Environment env) {
        int dimensions = env.getProperty("PRODUCT_IMAGE_EMBEDDING_DIMENSIONS", Integer.class, 768);
        if (!Set.of(768, 1536, 3072).contains(dimensions))
            throw new IllegalArgumentException("Unsupported image embedding dimensions");
        boolean fixture = "test".equals(env.getProperty("MIROIR_PROFILE"));
        String base =
                fixture
                        ? env.getProperty(
                                "MIROIR_TEST_GEMINI_URL",
                                "https://generativelanguage.googleapis.com/v1beta")
                        : "https://generativelanguage.googleapis.com/v1beta";
        Set<String> hosts =
                Arrays.stream(
                                env.getProperty("PRODUCT_IMAGE_ALLOWED_HOSTS", "res.cloudinary.com")
                                        .split(","))
                        .map(String::trim)
                        .map(String::toLowerCase)
                        .filter(value -> !value.isBlank())
                        .collect(Collectors.toSet());
        return new GeminiProductImageGateway(
                http,
                json,
                circuits,
                env.getProperty("GEMINI_API_KEY", ""),
                base,
                env.getProperty("PRODUCT_IMAGE_ANALYSIS_MODEL", "gemini-3.5-flash-lite"),
                env.getProperty("PRODUCT_IMAGE_EMBEDDING_MODEL", "gemini-embedding-2"),
                dimensions,
                hosts,
                fixture);
    }

    @Bean
    public ProductImageSearch productImageSearch(
            MongoTemplate mongo, GeminiProductImageGateway gateway, Environment env) {
        return new MongoProductImageSearch(
                mongo,
                gateway,
                env.getProperty(
                        "MONGODB_PRODUCT_IMAGE_VECTOR_INDEX", "products_image_embedding_index"),
                env.getProperty("MONGODB_PRODUCT_VECTOR_INDEX", "products_embedding_index"),
                env.getProperty("PRODUCT_IMAGE_RETRIEVAL_ENABLED", Boolean.class, true));
    }

    @Bean
    public ProductImageService productImageService(
            ProductImageWork work,
            GeminiProductImageGateway gateway,
            ProductManagementQueries queries,
            ProductSupport products,
            AiUpdateSupport textUpdates,
            Environment env) {
        return new ProductImageService(
                work,
                gateway,
                queries,
                products,
                textUpdates,
                Clock.systemUTC(),
                env.getProperty("PRODUCT_IMAGE_AI_ENABLED", Boolean.class, true));
    }
}
