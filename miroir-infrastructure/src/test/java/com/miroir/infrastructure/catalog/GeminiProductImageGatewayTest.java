package com.miroir.infrastructure.catalog;

import static com.miroir.domain.shared.Values.*;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.shared.*;
import com.miroir.domain.catalog.model.ProductRankFusion;
import com.miroir.infrastructure.json.JacksonJsonAdapter;
import com.miroir.infrastructure.resilience.AiCircuitBreakers;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.*;

import javax.imageio.ImageIO;

class GeminiProductImageGatewayTest {
    @Test
    void boundedImageDownloadAcceptsValidPhotosAndRejectsRedirectsAndOversizedBodies()
            throws Exception {
        var server =
                com.sun.net.httpserver.HttpServer.create(
                        new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB), "png", output);
        server.createContext(
                "/image",
                exchange -> {
                    exchange.sendResponseHeaders(200, output.size());
                    try (var body = exchange.getResponseBody()) {
                        body.write(output.toByteArray());
                    }
                });
        server.createContext(
                "/redirect",
                exchange -> {
                    exchange.getResponseHeaders().add("Location", "http://169.254.169.254/private");
                    exchange.sendResponseHeaders(302, -1);
                    exchange.close();
                });
        server.createContext(
                "/large",
                exchange -> {
                    exchange.sendResponseHeaders(200, 9 * 1024 * 1024);
                    try (var body = exchange.getResponseBody()) {
                        body.write(new byte[9 * 1024 * 1024]);
                    } catch (java.io.IOException cancelled) {
                        /* Client cancels as soon as its byte limit is exceeded. */
                    }
                });
        server.start();
        try {
            var gateway =
                    new GeminiProductImageGateway(
                            (a, b, c, d, e) -> {
                                throw new AssertionError();
                            },
                            new JacksonJsonAdapter(),
                            AiCircuitBreakers.defaults(),
                            "fixture",
                            "unused",
                            "vision",
                            "image",
                            3,
                            Set.of(),
                            true);
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            assertEquals("image/jpeg", gateway.load(base + "/image").mimeType());
            assertEquals(
                    502,
                    assertThrows(ApiFailure.class, () -> gateway.load(base + "/redirect"))
                            .status());
            assertEquals(
                    400,
                    assertThrows(ApiFailure.class, () -> gateway.load(base + "/large")).status());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void imageAnalysisCircuitStopsOutboundWithoutDisablingImageEmbeddingAndCanRecover() {
        var configurations =
                new EnumMap<
                        AiCircuitBreakers.Operation,
                        io.github.resilience4j.circuitbreaker.CircuitBreakerConfig>(
                        AiCircuitBreakers.Operation.class);
        for (var operation : AiCircuitBreakers.Operation.values()) {
            configurations.put(
                    operation,
                    AiCircuitBreakers.defaultConfig(operation)
                            .minimumNumberOfCalls(2)
                            .waitDurationInOpenState(java.time.Duration.ofMillis(200))
                            .build());
        }
        var breakers = new AiCircuitBreakers(configurations, null, true);
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var healthy = new java.util.concurrent.atomic.AtomicBoolean(false);
        var json = new JacksonJsonAdapter();
        var gateway =
                new GeminiProductImageGateway(
                        (method, url, headers, body, timeout) -> {
                            if (url.contains(":embedContent"))
                                return m("embedding", m("values", List.of(.1, .2, .3)));
                            calls.incrementAndGet();
                            if (!healthy.get())
                                throw new ProviderException(503, m("message", "fixture outage"));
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
                                                                            json.encode(
                                                                                    m(
                                                                                            "category",
                                                                                            "shirt",
                                                                                            "colors",
                                                                                            List
                                                                                                    .of(),
                                                                                            "pattern",
                                                                                            "",
                                                                                            "visualDescription",
                                                                                            "",
                                                                                            "styleTags",
                                                                                            List
                                                                                                    .of(),
                                                                                            "occasionTags",
                                                                                            List
                                                                                                    .of(),
                                                                                            "requiresProductSelection",
                                                                                            false))))))));
                        },
                        json,
                        breakers,
                        "fixture",
                        "https://provider.invalid",
                        "vision",
                        "gemini-embedding-2",
                        3,
                        Set.of(),
                        false);
        var image =
                new com.miroir.application.catalog.image.ProductImageGateway.Image(
                        new byte[] {1}, "image/jpeg", "hash");
        assertThrows(ProviderException.class, () -> gateway.analyze(image));
        assertThrows(ProviderException.class, () -> gateway.analyze(image));
        var open =
                assertThrows(
                        com.miroir.application.styling.AiFailure.class,
                        () -> gateway.analyze(image));
        assertEquals(503, open.status());
        assertTrue(open.retryable());
        assertEquals(2, calls.get());
        assertEquals(3, gateway.embed(image).dimensions());
        healthy.set(true);
        org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(
                java.time.Duration.ofSeconds(2),
                () -> {
                    while (true) {
                        try {
                            assertEquals("shirt", gateway.analyze(image).category());
                            break;
                        } catch (com.miroir.application.styling.AiFailure waiting) {
                            Thread.sleep(10);
                        }
                    }
                });
    }

    private GeminiProductImageGateway gateway(HttpPort http) {
        return new GeminiProductImageGateway(
                http,
                new JacksonJsonAdapter(),
                AiCircuitBreakers.defaults(),
                "fixture",
                "https://provider.invalid",
                "vision",
                "gemini-embedding-2",
                3,
                Set.of("res.cloudinary.com"),
                false);
    }

    @Test
    void sendsActualImageBytesAndKeepsTextQueryInTheSameEmbeddingConfiguration() throws Exception {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB), "png", output);
        var image = GeminiProductImageGateway.normalize(output.toByteArray());
        List<String> modes = new ArrayList<>();
        var gateway =
                gateway(
                        (method, url, headers, body, timeout) -> {
                            assertEquals("fixture", headers.get("x-goog-api-key"));
                            assertEquals(3, obj(body).get("outputDimensionality"));
                            var parts = docs(at(obj(body), "content.parts"));
                            if (parts.getFirst().containsKey("inlineData")) {
                                assertArrayEquals(
                                        image.bytes(),
                                        Base64.getDecoder()
                                                .decode(
                                                        text(
                                                                obj(
                                                                        parts.getFirst()
                                                                                .get("inlineData")),
                                                                "data")));
                                modes.add("image");
                            } else {
                                assertEquals("white shirt", text(parts.getFirst(), "text"));
                                modes.add("text");
                            }
                            return m("embedding", m("values", List.of(.1, .2, .3)));
                        });
        assertEquals(3, gateway.embed(image).dimensions());
        assertEquals("gemini-embedding-2", gateway.query("white shirt").model());
        assertEquals(List.of("image", "text"), modes);
    }

    @Test
    void validatesStructuredAttributesAndIgnoresUnapprovedCommercialFields() {
        var json = new JacksonJsonAdapter();
        var attributes =
                m(
                        "category",
                        "shirt",
                        "colors",
                        List.of("white"),
                        "pattern",
                        "solid",
                        "visualDescription",
                        "Áo trắng",
                        "styleTags",
                        List.of("minimal"),
                        "occasionTags",
                        List.of("office"),
                        "requiresProductSelection",
                        false,
                        "price",
                        1,
                        "stockQuantity",
                        999);
        var gateway =
                gateway(
                        (method, url, headers, body, timeout) ->
                                m(
                                        "candidates",
                                        List.of(
                                                m(
                                                        "content",
                                                        m(
                                                                "parts",
                                                                List.of(
                                                                        m(
                                                                                "text",
                                                                                json.encode(
                                                                                        attributes))))))));
        var result =
                gateway.analyze(
                        new com.miroir.application.catalog.image.ProductImageGateway.Image(
                                new byte[] {1}, "image/jpeg", "hash"));
        assertEquals("shirt", result.category());
        assertEquals(List.of("white"), result.colors());
        assertFalse(result.requiresProductSelection());
    }

    @Test
    void rejectsPrivateHostsRedirectTargetsAndMalformedImagesWithoutNetworkCalls() {
        var gateway =
                gateway(
                        (a, b, c, d, e) -> {
                            throw new AssertionError("No provider call expected");
                        });
        for (String url :
                List.of(
                        "http://127.0.0.1/a.jpg",
                        "https://169.254.169.254/a.jpg",
                        "https://res.cloudinary.com.evil.example/a.jpg",
                        "file:///tmp/image.jpg",
                        "https://user@res.cloudinary.com/a.jpg")) {
            assertThrows(ApiFailure.class, () -> gateway.load(url));
        }
        assertThrows(
                ApiFailure.class, () -> GeminiProductImageGateway.normalize(new byte[] {1, 2, 3}));
    }

    @Test
    void rejectsWrongDimensionsAndNonNumericVectorValues() {
        var image =
                new com.miroir.application.catalog.image.ProductImageGateway.Image(
                        new byte[] {1}, "image/jpeg", "hash");
        assertThrows(
                ApiFailure.class,
                () ->
                        gateway((a, b, c, d, e) -> m("embedding", m("values", List.of(.1, .2))))
                                .embed(image));
        assertThrows(
                ApiFailure.class,
                () ->
                        gateway(
                                        (a, b, c, d, e) ->
                                                m("embedding", m("values", List.of("bad", .2, .3))))
                                .embed(image));
    }

    @Test
    void rankFusionPromotesSharedCandidatesAndNeverDuplicatesProductIds() {
        var fused = ProductRankFusion.fuse(List.of("a", "b", "a"), List.of("b", "c"), 3);
        assertEquals(
                List.of("b", "a", "c"), fused.stream().map(ProductRankFusion.Ranked::id).toList());
        assertTrue(fused.stream().allMatch(item -> item.score() > 0 && item.score() <= 1));
    }
}
