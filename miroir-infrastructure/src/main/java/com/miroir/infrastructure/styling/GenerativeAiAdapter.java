package com.miroir.infrastructure.styling;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.*;
import com.miroir.application.styling.*;
import com.miroir.infrastructure.resilience.AiCircuitBreakers;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Supplier;

public final class GenerativeAiAdapter implements AiGateway {
    private final HttpPort http;
    private final AiCircuitBreakers circuits;
    private final JsonPort json;
    private final Map<String, String> config;
    private final String stylistPrompt;
    private final Map<String, Object> schema;
    private final Object embeddingLock = new Object();
    private long lastEmbedding;

    public GenerativeAiAdapter(HttpPort h, JsonPort j, Map<String, String> c) {
        this(h, j, c, AiCircuitBreakers.defaults());
    }

    public GenerativeAiAdapter(
            HttpPort h, JsonPort j, Map<String, String> c, AiCircuitBreakers circuits) {
        http = h;
        this.circuits = circuits;
        json = j;
        config = c;
        stylistPrompt = resource("prompts/stylist.txt");
        schema = json.decode(resource("prompts/stylist-schema.json"));
    }

    private Map<String, Object> geminiRequest(
            AiCircuitBreakers.Operation operation,
            String method,
            String url,
            Map<String, String> headers,
            Object body,
            int timeout) {
        try {
            return circuits.execute(operation, () -> {
                if (operation == AiCircuitBreakers.Operation.GEMINI_EMBEDDING) {
                    pause(integer("GEMINI_EMBEDDING_MIN_INTERVAL_MS", 750, 0, 10000)
                            - (System.currentTimeMillis() - lastEmbedding));
                    lastEmbedding = System.currentTimeMillis();
                }
                return http.request(method, url, headers, body, timeout);
            });
        } catch (AiCircuitBreakers.Open error) {
            throw new AiFailure(503, "GEMINI_CIRCUIT_OPEN", error.getMessage(), true);
        }
    }

    private String resource(String name) {
        try (var stream = getClass().getClassLoader().getResourceAsStream(name)) {
            if (stream == null) throw new IllegalStateException("Missing prompt resource: " + name);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private String env(String k, String fallback) {
        return config.getOrDefault(k, fallback);
    }

    private int integer(String k, int fallback, int min, int max) {
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(env(k, String.valueOf(fallback)))));
        } catch (Exception e) {
            return fallback;
        }
    }

    private void pause(long ms) {
        if (ms <= 0) return;
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AiFailure(503, "GEMINI_REQUEST_FAILED", "AI request interrupted.", true);
        }
    }

    private String key() {
        String key = env("GEMINI_API_KEY", "");
        if (key.isBlank())
            throw new ApiFailure(503, "Gemini is not configured. Set GEMINI_API_KEY.");
        return key;
    }

    private Map<String, Object> retry(
            String action, String model, int retries, Supplier<Map<String, Object>> request) {
        RuntimeException last = null;
        for (int attempt = 0; attempt <= retries; attempt++) {
            try {
                return request.get();
            } catch (RuntimeException e) {
                if (e instanceof AiFailure failure && "GEMINI_CIRCUIT_OPEN".equals(failure.code())) {
                    throw failure;
                }
                last = e;
                int status =
                        e instanceof ProviderException p
                                ? p.status()
                                : e instanceof ApiFailure a ? a.status() : 502;
                boolean transientError = Set.of(408, 429, 500, 502, 503, 504).contains(status);
                if (!transientError || attempt == retries) {
                    String message =
                            e instanceof ProviderException p
                                    ? str(at(p.data(), "error.message"))
                                    : e.getMessage();
                    throw new AiFailure(
                            status == 429 ? 503 : status,
                            status == 429 ? "GEMINI_RATE_LIMITED" : "GEMINI_REQUEST_FAILED",
                            "Gemini "
                                    + action
                                    + " failed for model \""
                                    + model
                                    + "\" with status "
                                    + status
                                    + ": "
                                    + message,
                            transientError);
                }
                long base = integer("GEMINI_RETRY_BASE_DELAY_MS", 1000, 100, 60000);
                long delay = base * (1L << attempt), serverDelay = 0;
                if (e instanceof ProviderException p)
                    for (var detail : docs(at(p.data(), "error.details")))
                        if (text(detail, "@type").endsWith("google.rpc.RetryInfo"))
                            try {
                                serverDelay =
                                        (long)
                                                Math.ceil(
                                                        Double.parseDouble(
                                                                        text(detail, "retryDelay")
                                                                                .replace("s", ""))
                                                                * 1000);
                            } catch (Exception ignored) {
                            }
                pause(
                        Math.min(
                                integer("GEMINI_RETRY_MAX_DELAY_MS", 30000, 1000, 120000),
                                Math.max(
                                        serverDelay,
                                        delay + (long) (delay * .25 * Math.random()))));
            }
        }
        throw last;
    }

    public List<Object> embed(String text) {
        String key = key(), model = env("GEMINI_EMBEDDING_MODEL", "gemini-embedding-2");
        var response =
                retry(
                        "embedding",
                        model,
                        integer("GEMINI_EMBEDDING_RETRY_COUNT", 4, 0, 8),
                        () -> {
                            synchronized (embeddingLock) {
                                return geminiRequest(
                                        AiCircuitBreakers.Operation.GEMINI_EMBEDDING,
                                        "POST",
                                        env(
                                                        "GEMINI_BASE_URL",
                                                        "https://generativelanguage.googleapis.com/v1beta")
                                                + "/models/"
                                                + model
                                                + ":embedContent?key="
                                                + key,
                                        Map.of(),
                                        m(
                                                "model",
                                                "models/" + model,
                                                "content",
                                                m("parts", List.of(m("text", text)))),
                                        integer("GEMINI_EMBEDDING_TIMEOUT_MS", 30000, 1000, 120000)
                                                / 1000);
                            }
                        });
        var values = arr(at(response, "embedding.values"));
        if (values.isEmpty())
            throw new ApiFailure(502, "Gemini embedding response did not include values.");
        return values;
    }

    private String responseText(Map<String, Object> response) {
        var candidates = docs(response.get("candidates"));
        if (candidates.isEmpty()) return "";
        return docs(at(candidates.getFirst(), "content.parts")).stream()
                .map(p -> com.miroir.domain.shared.Values.text(p, "text"))
                .collect(java.util.stream.Collectors.joining());
    }

    private Map<String, Object> parse(String text) {
        String trimmed = text.trim();
        var fence =
                java.util.regex.Pattern.compile(
                                "```(?:json)?\\s*([\\s\\S]*?)```",
                                java.util.regex.Pattern.CASE_INSENSITIVE)
                        .matcher(trimmed);
        if (fence.find()) trimmed = fence.group(1).trim();
        int start = trimmed.indexOf('{'), end = trimmed.lastIndexOf('}');
        return json.decode(
                start >= 0 && end >= start ? trimmed.substring(start, end + 1) : trimmed);
    }

    public Map<String, Object> recommend(Map<String, Object> payload) {
        String provider =
                env(
                                "STYLIST_GENERATION_PROVIDER",
                                env("GROQ_API_KEY", "").isBlank() ? "gemini" : "groq")
                        .toLowerCase(Locale.ROOT);
        if ("groq".equals(provider)) {
            String key = env("GROQ_API_KEY", "");
            if (key.isBlank())
                throw new ApiFailure(503, "Groq is not configured. Set GROQ_API_KEY.");
            String model = env("GROQ_GENERATION_MODEL", "openai/gpt-oss-20b");
            var response =
                    retry(
                            "generation",
                            model,
                            integer("GROQ_RETRY_COUNT", 1, 0, 5),
                            () ->
                                    http.request(
                                            "POST",
                                            env(
                                                    "GROQ_CHAT_COMPLETIONS_URL",
                                                    "https://api.groq.com/openai/v1/chat/completions"),
                                            Map.of("Authorization", "Bearer " + key),
                                            m(
                                                    "model",
                                                    model,
                                                    "messages",
                                                    List.of(
                                                            m(
                                                                    "role",
                                                                    "system",
                                                                    "content",
                                                                    stylistPrompt),
                                                            m(
                                                                    "role",
                                                                    "user",
                                                                    "content",
                                                                    json.encode(payload))),
                                                    "temperature",
                                                    .35,
                                                    "response_format",
                                                    m("type", "json_object")),
                                            integer("GROQ_TIMEOUT_MS", 90000, 1000, 180000)
                                                    / 1000));
            var choices = docs(response.get("choices"));
            String text = choices.isEmpty() ? "" : str(at(choices.getFirst(), "message.content"));
            if (text.isBlank()) throw new ApiFailure(502, "Groq generation response was empty.");
            return parse(text);
        }
        if (!"gemini".equals(provider))
            throw new ApiFailure(
                    500,
                    "Unsupported STYLIST_GENERATION_PROVIDER \""
                            + provider
                            + "\". Use \"groq\" or \"gemini\".");
        String key = key(), model = env("GEMINI_GENERATION_MODEL", "gemini-3.5-flash");
        var generation = m("responseMimeType", "application/json", "responseSchema", schema);
        if (!model.toLowerCase(Locale.ROOT).startsWith("gemini-3"))
            generation.put("temperature", .35);
        var response =
                retry(
                        "generation",
                        model,
                        integer("GEMINI_RETRY_COUNT", 1, 0, 5),
                        () ->
                                geminiRequest(
                        AiCircuitBreakers.Operation.GEMINI_GENERATION,
                                        "POST",
                                        env(
                                                        "GEMINI_BASE_URL",
                                                        "https://generativelanguage.googleapis.com/v1beta")
                                                + "/models/"
                                                + model
                                                + ":generateContent?key="
                                                + key,
                                        Map.of(),
                                        m(
                                                "systemInstruction",
                                                m("parts", List.of(m("text", stylistPrompt))),
                                                "generationConfig",
                                                generation,
                                                "contents",
                                                List.of(
                                                        m(
                                                                "role",
                                                                "user",
                                                                "parts",
                                                                List.of(
                                                                        m(
                                                                                "text",
                                                                                json.encode(
                                                                                        payload)))))),
                                        integer("GEMINI_TIMEOUT_MS", 90000, 1000, 180000) / 1000));
        String text = responseText(response);
        if (text.isBlank()) throw new ApiFailure(502, "Gemini generation response was empty.");
        return parse(text);
    }

    public Map<String, Object> recommend(
            com.miroir.application.styling.model.OutfitGenerationInput input) {
        return recommend(OutfitPromptEncoder.encode(input));
    }

    public String generate(String prompt, boolean asJson, int timeout) {
        String key = key(), model = env("GEMINI_GENERATION_MODEL", "gemini-2.5-flash");
        var generation = m("temperature", .1);
        if (asJson) generation.put("responseMimeType", "application/json");
        var response =
                geminiRequest(
                        AiCircuitBreakers.Operation.GEMINI_GENERATION,
                        "POST",
                        env("GEMINI_BASE_URL", "https://generativelanguage.googleapis.com/v1beta")
                                + "/models/"
                                + model
                                + ":generateContent?key="
                                + key,
                        Map.of(),
                        m(
                                "generationConfig",
                                generation,
                                "contents",
                                List.of(m("role", "user", "parts", List.of(m("text", prompt))))),
                        timeout);
        return responseText(response);
    }
}
