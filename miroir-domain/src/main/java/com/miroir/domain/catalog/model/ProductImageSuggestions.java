package com.miroir.domain.catalog.model;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Visual suggestions only: never price, stock, size, material composition or brand. */
public record ProductImageSuggestions(
        String category,
        List<String> colors,
        String pattern,
        String visualDescription,
        List<String> styleTags,
        List<String> occasionTags,
        boolean requiresProductSelection) {
    private static final Set<String> CATEGORIES =
            Set.of(
                    "shirt",
                    "t-shirt",
                    "blouse",
                    "jacket",
                    "coat",
                    "sweater",
                    "pants",
                    "jeans",
                    "shorts",
                    "dress",
                    "skirt",
                    "shoes",
                    "accessory",
                    "other");

    public ProductImageSuggestions {
        category = clean(category, 60).toLowerCase(Locale.ROOT);
        if (!category.isEmpty() && !CATEGORIES.contains(category)) {
            throw new IllegalArgumentException("Unsupported image category");
        }
        colors = labels(colors);
        pattern = clean(pattern, 80);
        visualDescription = clean(visualDescription, 1500);
        styleTags = labels(styleTags);
        occasionTags = labels(occasionTags);
    }

    private static String clean(String text, int maximum) {
        String value = text == null ? "" : text.trim();
        if (value.length() > maximum)
            throw new IllegalArgumentException("Image suggestion is too long");
        return value;
    }

    private static List<String> labels(List<String> values) {
        if (values == null) return List.of();
        if (values.size() > 12) throw new IllegalArgumentException("Too many image labels");
        return values.stream()
                .map(value -> clean(value, 60))
                .filter(value -> !value.isBlank())
                .distinct()
                .toList();
    }
}
