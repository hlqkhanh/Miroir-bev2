package com.miroir.domain.catalog;

import static com.miroir.domain.shared.Values.*;

import java.util.*;

public final class AdminProductPolicy {
    private AdminProductPolicy() {}

    public static ProductPolicy.Normalized normalize(Map<String, Object> b, boolean partial) {
        var out = m();
        List<String> errors = new ArrayList<>();
        if (!partial && text(b, "name").isBlank()) errors.add("name is required.");
        if (!partial && !b.containsKey("price")) errors.add("price is required.");
        for (String k :
                List.of(
                        "name",
                        "category",
                        "description",
                        "material",
                        "fitType",
                        "imageUrl",
                        "imagePublicId")) if (b.containsKey(k)) out.put(k, text(b, k).trim());
        for (String k : List.of("colors", "sizes", "styleTags", "occasionTags"))
            if (b.containsKey(k)) out.put(k, ProductPolicy.strings(b.get(k)));
        if (b.containsKey("price")) {
            double price = ProductPolicy.numberValue(b.get("price"));
            if (text(b, "price").isBlank() || !Double.isFinite(price) || price < 0)
                errors.add("price must be a non-negative number.");
            else out.put("price", price);
        }
        for (String k : List.of("gender", "availability", "status"))
            if (b.containsKey(k)) {
                List<String> values =
                        switch (k) {
                            case "gender" -> List.of("female", "male", "unisex");
                            case "availability" -> List.of("in_stock", "out_of_stock");
                            default -> List.of("draft", "published", "archived", "trashed");
                        };
                if (values.contains(str(b.get(k)))) out.put(k, b.get(k));
                else errors.add(k + " must be one of: " + String.join(", ", values) + ".");
            }
        if (!text(out, "imageUrl").isBlank()
                && !text(out, "imageUrl").matches("(?i)^https?://\\S+$"))
            errors.add("imageUrl must be a valid http(s) URL.");
        return new ProductPolicy.Normalized(out, errors);
    }
}
