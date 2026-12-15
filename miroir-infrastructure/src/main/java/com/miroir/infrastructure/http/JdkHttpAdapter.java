package com.miroir.infrastructure.http;

import com.miroir.application.shared.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;

public final class JdkHttpAdapter implements HttpPort {
    private final JsonPort json;
    private final HttpClient client;

    public JdkHttpAdapter(JsonPort json) {
        this.json = json;
        client =
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(10))
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .build();
    }

    public Map<String, Object> request(
            String method, String url, Map<String, String> headers, Object body, int timeout) {
        try {
            var b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(timeout));
            headers.forEach(b::header);
            if (body != null) {
                if (!headers.containsKey("Content-Type"))
                    b.header("Content-Type", "application/json");
                b.method(method, HttpRequest.BodyPublishers.ofString(json.encode(body)));
            } else b.method(method, HttpRequest.BodyPublishers.noBody());
            var r = client.send(b.build(), HttpResponse.BodyHandlers.ofString());
            Map<String, Object> data;
            try {
                data = json.decode(r.body());
            } catch (Exception e) {
                data = Map.of("message", r.body());
            }
            if (r.statusCode() < 200 || r.statusCode() >= 300)
                throw new ProviderException(r.statusCode(), data);
            return data;
        } catch (ProviderException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiFailure(503, "External service request was interrupted.");
        } catch (java.net.http.HttpTimeoutException e) {
            throw new ApiFailure(504, "External service request timed out.");
        } catch (Exception e) {
            throw new ApiFailure(502, "External service request failed.");
        }
    }
}
