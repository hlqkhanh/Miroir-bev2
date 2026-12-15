package com.miroir.config;

import com.miroir.application.shared.*;
import com.miroir.application.styling.AiGateway;

import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;

import java.util.*;

@Configuration
public class StylingConfig {
    @Bean
    public AiGateway ai(HttpPort http, JsonPort json, Environment e,
            com.miroir.infrastructure.resilience.AiCircuitBreakers circuits) {
        Map<String, String> c = new HashMap<>();
        for (String k :
                List.of(
                        "GEMINI_API_KEY",
                        "GROQ_API_KEY",
                        "GEMINI_EMBEDDING_MODEL",
                        "GEMINI_GENERATION_MODEL",
                        "GEMINI_EMBEDDING_RETRY_COUNT",
                        "GEMINI_EMBEDDING_MIN_INTERVAL_MS",
                        "GEMINI_EMBEDDING_TIMEOUT_MS",
                        "GEMINI_RETRY_COUNT",
                        "GEMINI_TIMEOUT_MS",
                        "GEMINI_RETRY_BASE_DELAY_MS",
                        "GEMINI_RETRY_MAX_DELAY_MS",
                        "STYLIST_GENERATION_PROVIDER",
                        "GROQ_GENERATION_MODEL",
                        "GROQ_RETRY_COUNT",
                        "GROQ_TIMEOUT_MS"))
            if (e.getProperty(k) != null) c.put(k, e.getProperty(k));
        if ("test".equals(e.getProperty("MIROIR_PROFILE"))) {
            if (e.getProperty("MIROIR_TEST_GEMINI_URL") != null)
                c.put("GEMINI_BASE_URL", e.getProperty("MIROIR_TEST_GEMINI_URL"));
            if (e.getProperty("MIROIR_TEST_GROQ_URL") != null)
                c.put("GROQ_CHAT_COMPLETIONS_URL", e.getProperty("MIROIR_TEST_GROQ_URL"));
        }
        return new com.miroir.infrastructure.styling.GenerativeAiAdapter(http, json, c, circuits);
    }
}
