package com.miroir.infrastructure.http;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.media.BinaryHttpPort;
import com.miroir.application.shared.*;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

public final class JdkBinaryHttpAdapter implements BinaryHttpPort {
    private final JsonPort json;
    private final HttpClient client =
            HttpClient.newBuilder()
                    .version(HttpClient.Version.HTTP_1_1)
                    .connectTimeout(Duration.ofSeconds(10))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();

    public JdkBinaryHttpAdapter(JsonPort j) {
        json = j;
    }

    public UseCaseRequest.Upload download(String url, String filename, int timeout) {
        try {
            var request =
                    HttpRequest.newBuilder(URI.create(url))
                            .timeout(Duration.ofSeconds(timeout))
                            .header("User-Agent", "MIROIR/1.0")
                            .GET()
                            .build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (var stream = response.body()) {
                if (response.statusCode() < 200 || response.statusCode() >= 300)
                    throw new ApiFailure(502, "Could not download image.");
                String type = response.headers().firstValue("content-type").orElse("");
                if (!type.startsWith("image/"))
                    throw new ApiFailure(
                            502, "Selected product image URL did not return an image.");
                byte[] bytes = stream.readNBytes(10 * 1024 * 1024 + 1);
                if (bytes.length > 10 * 1024 * 1024)
                    throw new ApiFailure(400, "Uploaded file is too large.");
                return new UseCaseRequest.Upload("image", filename, type.split(";")[0], bytes);
            }
        } catch (ApiFailure e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiFailure(503, "Image request interrupted.");
        } catch (Exception e) {
            throw new ApiFailure(502, "Could not download image.");
        }
    }

    public Map<String, Object> multipart(
            String url,
            Map<String, String> headers,
            Map<String, String> fields,
            String fileField,
            UseCaseRequest.Upload file,
            int timeout) {
        try {
            String boundary = "miroir-" + UUID.randomUUID();
            var bytes = new ByteArrayOutputStream();
            for (var field : fields.entrySet())
                bytes.write(
                        ("--"
                                        + boundary
                                        + "\r\nContent-Disposition: form-data; name=\""
                                        + field.getKey()
                                        + "\"\r\n\r\n"
                                        + field.getValue()
                                        + "\r\n")
                                .getBytes(StandardCharsets.UTF_8));
            bytes.write(
                    ("--"
                                    + boundary
                                    + "\r\nContent-Disposition: form-data; name=\""
                                    + fileField
                                    + "\"; filename=\"upload.jpg\"\r\nContent-Type: "
                                    + file.contentType()
                                    + "\r\n\r\n")
                            .getBytes(StandardCharsets.UTF_8));
            bytes.write(file.bytes());
            bytes.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
            var request =
                    HttpRequest.newBuilder(URI.create(url))
                            .timeout(Duration.ofSeconds(timeout))
                            .header("Content-Type", "multipart/form-data; boundary=" + boundary);
            headers.forEach(request::header);
            var response =
                    client.send(
                            request.POST(
                                            HttpRequest.BodyPublishers.ofByteArray(
                                                    bytes.toByteArray()))
                                    .build(),
                            HttpResponse.BodyHandlers.ofString());
            var data = json.decode(response.body());
            if (response.statusCode() < 200 || response.statusCode() >= 300)
                throw new ProviderException(response.statusCode(), data);
            return data;
        } catch (ProviderException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiFailure(503, "Image upload interrupted.");
        } catch (Exception e) {
            throw new ApiFailure(502, "Image upload request failed.");
        }
    }
}
