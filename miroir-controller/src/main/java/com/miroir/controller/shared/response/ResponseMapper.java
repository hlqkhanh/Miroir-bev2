package com.miroir.controller.shared.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.Field;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Maps existing application projections into concrete HTTP DTOs. No JSON string is returned. */
public final class ResponseMapper {
    private static final JsonMapper JSON =
            JsonMapper.builder()
                    .filterProvider(ResponseFieldFilter.provider())
                    .enable(
                            tools.jackson.databind.DeserializationFeature
                                    .FAIL_ON_UNKNOWN_PROPERTIES)
                    .build();

    /** Preserve missing versus explicit-null response fields across a cache round trip. */
    public <T> com.miroir.application.catalog.CatalogReadCache.Codec<T> cacheCodec(Class<T> type) {
        return new com.miroir.application.catalog.CatalogReadCache.Codec<>() {
            public String encode(T value) {
                return JSON.writeValueAsString(value);
            }

            public T decode(String value) {
                return read(JSON.readValue(value, Map.class), type);
            }
        };
    }
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);

    public <T> T read(Object source, Class<T> type) {
        if (source == null) return null;
        if (type.isInstance(source)) return type.cast(source);
        T result = JSON.convertValue(normalize(source), type);
        capture(source, result);
        return result;
    }

    private Object normalize(Object value) {
        if (value instanceof Date date) return DATE.format(date.toInstant());
        if (value != null && value.getClass().getName().equals("org.bson.types.ObjectId"))
            return value.toString();
        if (value instanceof Collection<?> list) return list.stream().map(this::normalize).toList();
        if (value instanceof Map<?, ?> fields) {
            var result = new LinkedHashMap<String, Object>();
            fields.forEach((key, item) -> result.put((String) key, normalize(item)));
            return result;
        }
        return value;
    }

    public <T> List<T> list(Collection<?> source, Class<T> type) {
        if (source == null) return null;
        return source.stream().map(value -> read(value, type)).toList();
    }

    /** Remove legacy envelope metadata before binding the typed response payload. */
    public <T> T payload(Object source, Class<T> type) {
        if (!(source instanceof Map<?, ?> fields)) return read(source, type);
        var payload = new LinkedHashMap<String, Object>();
        fields.forEach(
                (key, value) -> {
                    if (!"success".equals(key)
                            && !("message".equals(key)
                                    && (value == null || value instanceof String)))
                        payload.put((String) key, value);
                });
        return type == Void.class || payload.isEmpty() ? null : read(payload, type);
    }

    public <T> ResultMessage<T> result(Object source, Class<T> type, int code) {
        return envelope(source, payload(source, type), code);
    }

    public <T> ResultMessage<T> fieldResult(
            Map<String, Object> source, String field, Class<T> type, int code) {
        return envelope(source, read(source.get(field), type), code);
    }

    public <T> ResultMessage<List<T>> listFieldResult(
            Map<String, Object> source, String field, Class<T> type, int code) {
        return envelope(source, list((Collection<?>) source.get(field), type), code);
    }

    private <T> ResultMessage<T> envelope(Object source, T result, int code) {
        boolean success = code < 400;
        String message = success ? "success" : "Request failed";
        if (source instanceof Map<?, ?> fields) {
            if (fields.get("success") instanceof Boolean value) success = value;
            if (fields.get("message") instanceof String value) message = value;
            else if (!success && fields.get("errorMessage") instanceof String value)
                message = value;
        }
        return ResultUtil.of(success, message, code, result);
    }

    private void capture(Object source, Object target) {
        if (source instanceof List<?> values && target instanceof List<?> results) {
            for (int i = 0; i < values.size(); i++) capture(values.get(i), results.get(i));
        } else if (source instanceof Map<?, ?> values
                && target != null
                && target.getClass().isRecord()) {
            for (var component : target.getClass().getRecordComponents()) {
                var annotation = component.getAccessor().getAnnotation(JsonProperty.class);
                String name = annotation == null ? component.getName() : annotation.value();
                try {
                    capture(values.get(name), component.getAccessor().invoke(target));
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException("Cannot map response component " + name, e);
                }
            }
        } else if (source instanceof Map<?, ?> values && target instanceof ResponseDto response) {
            var keys = new HashSet<String>();
            values.keySet().forEach(key -> keys.add((String) key));
            response.fieldsPresent(keys);
            for (Field field : target.getClass().getFields()) {
                var annotation = field.getAnnotation(JsonProperty.class);
                String name = annotation == null ? field.getName() : annotation.value();
                try {
                    capture(values.get(name), field.get(target));
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException("Cannot map response field " + name, e);
                }
            }
        }
    }
}
