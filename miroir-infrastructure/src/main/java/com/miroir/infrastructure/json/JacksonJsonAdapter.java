package com.miroir.infrastructure.json;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.miroir.application.shared.JsonPort;
import java.io.IOException;
import java.util.*;
import org.bson.types.ObjectId;

public final class JacksonJsonAdapter implements JsonPort {
    private final ObjectMapper mapper = new ObjectMapper();

    public JacksonJsonAdapter() {
        mapper.enable(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN);
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mapper.setDateFormat(new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'"));
        mapper.setTimeZone(TimeZone.getTimeZone("UTC"));
        var module = new SimpleModule();
        module.addSerializer(
                ObjectId.class,
                new JsonSerializer<ObjectId>() {
                    public void serialize(ObjectId id, JsonGenerator g, SerializerProvider p)
                            throws IOException {
                        g.writeString(id.toHexString());
                    }
                });
        mapper.registerModule(module);
    }

    public String encode(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("JSON serialization failed", e);
        }
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> decode(String s) {
        try {
            return mapper.readValue(s, Map.class);
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid JSON", e);
        }
    }
}
