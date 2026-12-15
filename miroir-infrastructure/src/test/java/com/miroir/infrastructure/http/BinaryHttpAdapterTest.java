package com.miroir.infrastructure.http;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.shared.*;
import com.miroir.infrastructure.json.JacksonJsonAdapter;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class BinaryHttpAdapterTest {
    @Test
    void imageDownloadUsesHttpOneWithoutH2cUpgrade() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var upgrade = new AtomicReference<String>();
        byte[] image = new byte[] {0, 1, 2, 3, 4};
        server.createContext(
                "/image",
                exchange -> {
                    upgrade.set(exchange.getRequestHeaders().getFirst("Upgrade"));
                    exchange.getResponseHeaders().set("Content-Type", "image/png");
                    exchange.sendResponseHeaders(200, image.length);
                    exchange.getResponseBody().write(image);
                    exchange.close();
                });
        server.start();
        try {
            var adapter = new JdkBinaryHttpAdapter(new JacksonJsonAdapter());
            var downloaded =
                    adapter.download(
                            "http://127.0.0.1:" + server.getAddress().getPort() + "/image",
                            "photo.png",
                            5);
            assertNull(
                    upgrade.get(),
                    "Image origins that only support HTTP/1.1 must not receive an h2c upgrade");
            assertArrayEquals(image, downloaded.bytes());
            assertEquals("image/png", downloaded.contentType());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void sendsRealMultipartBodyAndPropagatesProviderFailure() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var captured = new AtomicReference<String>();
        server.createContext(
                "/upload",
                exchange -> {
                    captured.set(
                            new String(
                                    exchange.getRequestBody().readAllBytes(),
                                    StandardCharsets.ISO_8859_1));
                    assertEquals("test-only", exchange.getRequestHeaders().getFirst("X-Api-Key"));
                    byte[] body = "{\"image_id\":\"image-1\"}".getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                    exchange.close();
                });
        server.createContext(
                "/bad",
                exchange -> {
                    byte[] body = "{\"error\":\"quota\"}".getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(429, body.length);
                    exchange.getResponseBody().write(body);
                    exchange.close();
                });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            var adapter = new JdkBinaryHttpAdapter(new JacksonJsonAdapter());
            var file =
                    new UseCaseRequest.Upload(
                            "person", "photo.png", "image/png", new byte[] {0, 1, 2, 3});
            assertEquals(
                    "image-1",
                    adapter.multipart(
                                    base + "/upload",
                                    Map.of("X-Api-Key", "test-only"),
                                    Map.of("purpose", "tryon"),
                                    "person",
                                    file,
                                    5)
                            .get("image_id"));
            assertTrue(captured.get().contains("name=\"purpose\"\r\n\r\ntryon\r\n"));
            assertTrue(
                    captured.get()
                            .contains(
                                    "name=\"person\"; filename=\"upload.jpg\"\r\nContent-Type: image/png\r\n\r\n"));
            assertTrue(captured.get().endsWith("--\r\n"));
            assertThrows(
                    ProviderException.class,
                    () -> adapter.multipart(base + "/bad", Map.of(), Map.of(), "person", file, 5));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void refusesNonImageDownload() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/",
                exchange -> {
                    exchange.getResponseHeaders().set("Content-Type", "text/html");
                    exchange.sendResponseHeaders(200, 0);
                    exchange.close();
                });
        server.start();
        try {
            var adapter = new JdkBinaryHttpAdapter(new JacksonJsonAdapter());
            assertThrows(
                    ApiFailure.class,
                    () ->
                            adapter.download(
                                    "http://127.0.0.1:" + server.getAddress().getPort(),
                                    "photo.png",
                                    5));
        } finally {
            server.stop(0);
        }
    }
}
