package com.miroir.controller.shared.input;

import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

/** Servlet query/form transport adapter. First repeated value wins, as in the existing API. */
public final class RequestBinding {
    private static final JsonMapper JSON =
            JsonMapper.builder()
                    .disable(
                            tools.jackson.databind.DeserializationFeature
                                    .FAIL_ON_UNKNOWN_PROPERTIES)
                    .build();

    private RequestBinding() {}

    public static <T> java.util.List<T> array(String text, Class<T> type) {
        if (text == null || text.isBlank())
            throw new IllegalArgumentException("JSON array is required");
        var node = JSON.readTree(text);
        if (!node.isArray()) return java.util.List.of();
        var values = new java.util.ArrayList<T>();
        for (var item : node) values.add(JSON.treeToValue(item, type));
        return values;
    }

    public static <T> T parameters(Map<String, String[]> parameters, Class<T> type) {
        var node = JSON.createObjectNode();
        parameters.forEach(
                (name, values) -> {
                    if (values.length > 0) node.put(name, values[0]);
                });
        return JSON.treeToValue(node, type);
    }
}
