package com.miroir.infrastructure.styling;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.media.BinaryHttpPort;
import com.miroir.application.shared.*;
import com.miroir.application.styling.*;
import com.miroir.infrastructure.resilience.AiCircuitBreakers;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class TryOnHttpAdapter implements TryOnGateway {
    private final HttpPort http;
    private final AiCircuitBreakers circuits;
    private final BinaryHttpPort binary;
    private final String provider, piKey, genKey, piBase, genBase;

    public TryOnHttpAdapter(
            HttpPort h,
            BinaryHttpPort b,
            String p,
            String piKey,
            String genKey,
            String piBase,
            String genBase) {
        this(h, b, p, piKey, genKey, piBase, genBase, AiCircuitBreakers.defaults());
    }

    public TryOnHttpAdapter(
            HttpPort h,
            BinaryHttpPort b,
            String p,
            String piKey,
            String genKey,
            String piBase,
            String genBase,
            AiCircuitBreakers circuits) {
        http = h;
        this.circuits = circuits;
        binary = b;
        provider = p.trim().toLowerCase(Locale.ROOT);
        this.piKey = piKey;
        this.genKey = genKey;
        this.piBase = piBase;
        this.genBase = genBase;
    }

    private void check() {
        if (!List.of("piapi", "genlook").contains(provider))
            throw new TryOnFailure(
                    503, "TRYON_PROVIDER_UNSUPPORTED", "Unsupported TRYON_PROVIDER: " + provider);
        if ("genlook".equals(provider) && (genKey == null || genKey.isBlank()))
            throw new TryOnFailure(
                    503, "GENLOOK_NOT_CONFIGURED", "Missing GENLOOK_API_KEY in .env");
        if ("piapi".equals(provider) && (piKey == null || piKey.isBlank()))
            throw new ApiFailure(500, "Missing PIAPI_KEY in .env");
    }

    public String name() {
        return provider;
    }

    private String optimize(String url, boolean gen, boolean person) {
        if (!url.contains("res.cloudinary.com") || !url.contains("/image/upload/")) return url;
        if (gen) {
            if (url.contains("/image/upload/f_jpg,q_auto:good,c_pad,")) return url;
            return url.replace(
                    "/image/upload/",
                    "/image/upload/f_jpg,q_auto:good,c_pad,"
                            + (person ? "w_1200,h_1500" : "w_1200,h_1200")
                            + ",b_white/");
        }
        if (url.contains("/image/upload/c_") || url.contains("/image/upload/w_")) return url;
        return url.replace("/image/upload/", "/image/upload/c_scale,w_1024/");
    }

    private String state(Object value) {
        return switch (str(value).toUpperCase(Locale.ROOT)) {
            case "COMPLETED" -> "completed";
            case "FAILED", "CANCELLED" -> "failed";
            default -> "pending";
        };
    }

    private Map<String, Object> product(Object url, String title) {
        return m(
                "title",
                title,
                "images",
                List.of(m("source", m("url", optimize(str(url), true, false)))));
    }

    private Map<String, Object> piRequest(
            String method, String path, Object body, int attempts, int timeout) {
        for (int i = 0; ; i++)
            try {
                var operation = "GET".equals(method)
                        ? AiCircuitBreakers.Operation.PIAPI_STATUS
                        : AiCircuitBreakers.Operation.PIAPI_CREATE;
                return circuits.execute(operation, () -> http.request(
                        method, piBase + path, Map.of("x-api-key", piKey), body, timeout));
            } catch (AiCircuitBreakers.Open error) {
                if ("GET".equals(method)) return pending(path);
                throw new TryOnFailure(503, "PIAPI_CIRCUIT_OPEN", error.getMessage());
            } catch (RuntimeException e) {
                boolean transientError = e instanceof ApiFailure a && a.status() >= 502;
                if (transientError && i + 1 < attempts) {
                    try {
                        Thread.sleep(1000L * (i + 1));
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new ApiFailure(503, "Try-on request interrupted.");
                    }
                    continue;
                }
                String message = e.getMessage();
                int status = 503;
                if (e instanceof ProviderException p) {
                    message = str(at(p.data(), "error.message"));
                    if (message.isBlank()) message = text(p.data(), "message");
                    status = p.status() >= 400 && p.status() < 500 ? p.status() : 503;
                }
                if (message != null
                        && message.toLowerCase(Locale.ROOT)
                                .contains("task does not belong to the current account"))
                    throw new TryOnFailure(
                            409,
                            "TRYON_ACCOUNT_CHANGED",
                            "Lượt thử đồ này thuộc tài khoản API trước đó. Vui lòng tạo lượt thử đồ mới.");
                if (transientError && "GET".equals(method)) return pending(path);
                throw new TryOnFailure(
                        status,
                        "PIAPI_UNAVAILABLE",
                        message == null ? "PiAPI request failed." : message);
            }
    }

    private Map<String, Object> pending(String path) {
        return m(
                "code", 200,
                "data", m(
                        "task_id", path.substring(path.lastIndexOf('/') + 1),
                        "status", "pending",
                        "output", m("works", null),
                        "error", m("code", 0, "message", "")),
                "message", "PiAPI status check temporarily interrupted. Polling will continue.");
    }

    public Map<String, Object> create(String type, int batch, Map<String, Object> images) {
        check();
        if ("piapi".equals(provider)) {
            var input = m("batch_size", batch);
            for (String key :
                    "dress".equals(type)
                            ? List.of("model_input", "dress_input")
                            : List.of("model_input", "upper_input", "lower_input"))
                if (!text(images, key).isBlank())
                    input.put(key, optimize(text(images, key), false, false));
            return piRequest(
                    "POST",
                    "/task",
                    m(
                            "model",
                            "kling",
                            "task_type",
                            "ai_try_on",
                            "input",
                            input,
                            "config",
                            m("service_mode", "public")),
                    2,
                    60);
        }
        var person =
                binary.download(
                        optimize(text(images, "model_input"), true, true), "person.jpg", 45);
        var upload =
                binary.multipart(
                        genBase + "/images/upload",
                        Map.of("x-api-key", genKey, "User-Agent", "miroir-backend/1.0"),
                        Map.of("crop", "false", "keepForDays", "1"),
                        "file",
                        person,
                        60);
        List<Map<String, Object>> products = new ArrayList<>();
        if ("dress".equals(type)) {
            if (!text(images, "dress_input").isBlank())
                products.add(product(images.get("dress_input"), "Dress"));
        } else {
            if (!text(images, "upper_input").isBlank())
                products.add(product(images.get("upper_input"), "Upper garment"));
            if (!text(images, "lower_input").isBlank())
                products.add(product(images.get("lower_input"), "Lower garment"));
        }
        var response =
                http.request(
                        "POST",
                        genBase + "/try-on",
                        Map.of("x-api-key", genKey, "User-Agent", "miroir-backend/1.0"),
                        m(
                                "person",
                                m("image", m("source", m("id", upload.get("imageId")))),
                                "products",
                                products),
                        60);
        return m(
                "data",
                m(
                        "task_id",
                        response.get("generationId"),
                        "status",
                        state(response.get("status")),
                        "provider",
                        "genlook"));
    }

    public Map<String, Object> status(String id) {
        check();
        String encoded = URLEncoder.encode(id, StandardCharsets.UTF_8).replace("+", "%20");
        if ("piapi".equals(provider)) return piRequest("GET", "/task/" + encoded, null, 3, 30);
        var response =
                http.request(
                        "GET",
                        genBase + "/generations/" + encoded,
                        Map.of("x-api-key", genKey, "User-Agent", "miroir-backend/1.0"),
                        null,
                        60);
        String status = state(response.get("status"));
        return m(
                "data",
                m(
                        "task_id",
                        response.getOrDefault("generationId", id),
                        "status",
                        status,
                        "provider",
                        "genlook",
                        "output",
                        text(response, "resultImageUrl").isBlank()
                                ? null
                                : m("images", List.of(m("url", response.get("resultImageUrl")))),
                        "error",
                        "failed".equals(status)
                                ? m(
                                        "code",
                                        response.getOrDefault(
                                                "errorCode", "GENLOOK_GENERATION_FAILED"),
                                        "message",
                                        response.getOrDefault(
                                                "errorMessage",
                                                response.getOrDefault(
                                                        "message", "Genlook generation failed.")))
                                : null));
    }
}
