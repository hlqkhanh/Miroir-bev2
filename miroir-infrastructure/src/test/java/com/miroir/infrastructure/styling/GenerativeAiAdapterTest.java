package com.miroir.infrastructure.styling;

import static com.miroir.domain.shared.Values.*;
import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.shared.*;
import com.miroir.application.styling.AiFailure;
import com.miroir.infrastructure.json.JacksonJsonAdapter;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class GenerativeAiAdapterTest {
    @Test
    void retriesTemporaryHighDemandBeforeReturningRealGeneration() {
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        HttpPort http =
                (method, url, headers, payload, timeout) -> {
                    if (calls.incrementAndGet() == 1)
                        throw new ProviderException(
                                503,
                                m(
                                        "error",
                                        m(
                                                "message",
                                                "This model is currently experiencing high demand.")));
                    return m(
                            "candidates",
                            List.of(
                                    m(
                                            "content",
                                            m("parts", List.of(m("text", "{\"outfits\":[]}"))))));
                };
        var ai =
                new GenerativeAiAdapter(
                        http,
                        new JacksonJsonAdapter(),
                        Map.of(
                                "GEMINI_API_KEY",
                                "fixture-only",
                                "GEMINI_RETRY_COUNT",
                                "1",
                                "GEMINI_RETRY_BASE_DELAY_MS",
                                "100"));
        assertEquals(List.of(), ai.recommend(m("prompt", "shirt and pants")).get("outfits"));
        assertEquals(2, calls.get());
    }

    @Test
    void embedsUsingExistingModelAndPayload() {
        var body = new AtomicReference<Map<String, Object>>();
        HttpPort http =
                (method, url, headers, payload, timeout) -> {
                    assertEquals("POST", method);
                    assertTrue(url.contains("/models/gemini-embedding-2:embedContent"));
                    body.set(obj(payload));
                    return m("embedding", m("values", List.of(.1, .2, .3)));
                };
        var ai =
                new GenerativeAiAdapter(
                        http,
                        new JacksonJsonAdapter(),
                        Map.of(
                                "GEMINI_API_KEY",
                                "fake-test",
                                "GEMINI_EMBEDDING_MIN_INTERVAL_MS",
                                "0"));
        assertEquals(List.of(.1, .2, .3), ai.embed("blue shirt"));
        assertEquals("models/gemini-embedding-2", body.get().get("model"));
        assertEquals("blue shirt", docs(at(body.get(), "content.parts")).getFirst().get("text"));
    }

    @Test
    void parsesFencedGeminiJsonAndOmitsUnsupportedGemini3Temperature() {
        HttpPort http =
                (method, url, headers, payload, timeout) -> {
                    assertFalse(
                            obj(at(obj(payload), "generationConfig")).containsKey("temperature"));
                    return m(
                            "candidates",
                            List.of(
                                    m(
                                            "content",
                                            m(
                                                    "parts",
                                                    List.of(
                                                            m(
                                                                    "text",
                                                                    "```json\n{\"outfits\":[]}\n```"))))));
                };
        var ai =
                new GenerativeAiAdapter(
                        http, new JacksonJsonAdapter(), Map.of("GEMINI_API_KEY", "fake-test"));
        assertEquals(List.of(), ai.recommend(m("prompt", "shirt")).get("outfits"));
    }

    @Test
    void quotaFailureIsRetryableForCatalogFallbackWithoutCallingAnotherProvider() {
        HttpPort http =
                (method, url, headers, payload, timeout) -> {
                    throw new ProviderException(429, m("error", m("message", "quota")));
                };
        var ai =
                new GenerativeAiAdapter(
                        http,
                        new JacksonJsonAdapter(),
                        Map.of(
                                "GEMINI_API_KEY",
                                "fake-test",
                                "GEMINI_EMBEDDING_RETRY_COUNT",
                                "0",
                                "GEMINI_EMBEDDING_MIN_INTERVAL_MS",
                                "0"));
        assertThrows(AiFailure.class, () -> ai.embed("Prompt: blue shirt"));
    }
}
