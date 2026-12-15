package com.miroir.domain.styling;

import static com.miroir.domain.shared.Values.*;

import java.util.*;

public final class TryOnPolicy {
    private TryOnPolicy() {}

    public static int batch(Object v) {
        try {
            var matcher = java.util.regex.Pattern.compile("^[+-]?[0-9]+").matcher(str(v));
            return matcher.find() ? Math.max(1, Math.min(4, Integer.parseInt(matcher.group()))) : 1;
        } catch (Exception e) {
            return 1;
        }
    }

    public static String normalize(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT);
    }

    public static boolean lower(String s) {
        String n = normalize(s);
        return List.of(
                        "bottom",
                        "pants",
                        "trousers",
                        "jeans",
                        "skirt",
                        "shorts",
                        "chan vay",
                        "quan")
                .stream()
                .anyMatch(n::contains);
    }

    public static boolean dress(String s) {
        String n = normalize(s);
        return List.of("dress", "dam", "vay lien", "one-piece", "one piece", "jumpsuit").stream()
                .anyMatch(n::contains);
    }

    public static String failure(Map<String, Object> e) {
        String message =
                text(e, "message").isBlank() ? "Task failed to complete." : text(e, "message");
        return number(e.get("code")) == 10000 || message.matches("(?i)^internal error[.]?$")
                ? "Dịch vụ tạo ảnh chưa xử lý được lượt thử này (PiAPI 10000). Vui lòng thử lại sau hoặc"
                        + " chọn ảnh khác."
                : message;
    }

    private static void visit(Object value, Set<String> out) {
        if (value instanceof String s && s.startsWith("http")) out.add(s);
        else if (value instanceof List<?> l) l.forEach(v -> visit(v, out));
        else if (value instanceof Map<?, ?> m) m.values().forEach(v -> visit(v, out));
    }

    public static List<String> urls(Object value) {
        Set<String> out = new LinkedHashSet<>();
        visit(value, out);
        return new ArrayList<>(out);
    }

    public static String url(Object value) {
        if (value instanceof String s) return s.startsWith("http") ? s : null;
        if (value instanceof List<?> l) {
            for (var v : l) {
                String result = url(v);
                if (result != null) return result;
            }
        } else if (value instanceof Map<?, ?> m) {
            for (String k :
                    List.of(
                            "result_url",
                            "resultUrl",
                            "image_url",
                            "imageUrl",
                            "url",
                            "images",
                            "outputs",
                            "results",
                            "data")) {
                String result = url(m.get(k));
                if (result != null) return result;
            }
            for (var v : m.values()) {
                String result = url(v);
                if (result != null) return result;
            }
        }
        return null;
    }
}
