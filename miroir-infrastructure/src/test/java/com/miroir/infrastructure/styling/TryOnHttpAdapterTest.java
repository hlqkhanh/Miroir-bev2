package com.miroir.infrastructure.styling;

import static com.miroir.domain.shared.Values.*;
import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.media.BinaryHttpPort;
import com.miroir.application.shared.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class TryOnHttpAdapterTest {
    @Test
    void piapiCreatesNativeTaskWithOriginalPayloadAndEncodedTaskId() {
        AtomicReference<Map<String, Object>> payload = new AtomicReference<>();
        AtomicReference<String> target = new AtomicReference<>();
        HttpPort http =
                (method, url, headers, body, timeout) -> {
                    payload.set(obj(body));
                    target.set(url);
                    return m("data", m("task_id", "task-1", "status", "pending"));
                };
        var adapter =
                new TryOnHttpAdapter(
                        http,
                        null,
                        "piapi",
                        "fake",
                        null,
                        "http://provider.invalid/api/v1",
                        "http://unused.invalid");
        adapter.create(
                "dress",
                2,
                m(
                        "model_input",
                        "https://images.invalid/model.jpg",
                        "dress_input",
                        "https://images.invalid/dress.jpg"));
        assertEquals("kling", payload.get().get("model"));
        assertEquals("ai_try_on", payload.get().get("task_type"));
        assertEquals(2, at(payload.get(), "input.batch_size"));
        assertFalse(obj(payload.get().get("input")).containsKey("upper_input"));
        adapter.status("task /1");
        assertTrue(target.get().endsWith("/task/task%20%2F1"));
    }

    @Test
    void genlookUploadsPersonThenNormalizesGenerationResult() {
        BinaryHttpPort binary =
                new BinaryHttpPort() {
                    public UseCaseRequest.Upload download(String url, String name, int timeout) {
                        return new UseCaseRequest.Upload(
                                "image", name, "image/jpeg", new byte[] {1});
                    }

                    public Map<String, Object> multipart(
                            String url,
                            Map<String, String> headers,
                            Map<String, String> fields,
                            String field,
                            UseCaseRequest.Upload file,
                            int timeout) {
                        assertEquals("file", field);
                        assertEquals("false", fields.get("crop"));
                        return m("imageId", "person-1");
                    }
                };
        HttpPort http =
                (method, url, headers, body, timeout) -> {
                    if (method.equals("POST")) {
                        assertEquals("person-1", at(obj(body), "person.image.source.id"));
                        assertEquals(1, docs(obj(body).get("products")).size());
                        return m("generationId", "g1", "status", "queued");
                    }
                    return m(
                            "generationId",
                            "g1",
                            "status",
                            "completed",
                            "resultImageUrl",
                            "https://images.invalid/result.jpg");
                };
        var adapter =
                new TryOnHttpAdapter(
                        http,
                        binary,
                        "genlook",
                        null,
                        "fake",
                        "http://unused.invalid",
                        "http://provider.invalid/tryon/v1");
        assertEquals(
                "g1",
                at(
                        adapter.create(
                                "dress",
                                1,
                                m(
                                        "model_input",
                                        "https://images.invalid/model.jpg",
                                        "dress_input",
                                        "https://images.invalid/dress.jpg")),
                        "data.task_id"));
        var result = adapter.status("g1");
        assertEquals("completed", at(result, "data.status"));
        assertEquals(
                "https://images.invalid/result.jpg",
                docs(at(result, "data.output.images")).getFirst().get("url"));
    }
}
