package com.miroir.domain.catalog;

import static com.miroir.domain.shared.Values.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

public final class EmbeddingText {
    private EmbeddingText() {}

    public static String product(Map<String, Object> p) {
        String[][] fields = {
            {"Name", "name"},
            {"Category", "category"},
            {"Description", "description"},
            {"Colors", "colors"},
            {"Style tags", "styleTags", "style_tags"},
            {"Occasion tags", "occasionTags", "occasions"},
            {"Material", "material"},
            {"Gender", "gender"},
            {"Fit type", "fitType", "fit_type"}
        };
        List<String> lines = new ArrayList<>();
        for (var f : fields) {
            Object value = p.get(f[1]);
            if (value == null && f.length > 2) value = p.get(f[2]);
            if (value instanceof List<?> list) {
                if (list.isEmpty()) continue;
                value =
                        list.stream()
                                .filter(
                                        v ->
                                                v != null
                                                        && !str(v).isEmpty()
                                                        && !Boolean.FALSE.equals(v))
                                .map(v -> str(v))
                                .collect(java.util.stream.Collectors.joining(", "));
            } else if (value == null || str(value).isEmpty() || Boolean.FALSE.equals(value))
                continue;
            lines.add(f[0] + ": " + value);
        }
        return String.join("\n", lines);
    }

    public static String hash(String text) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
