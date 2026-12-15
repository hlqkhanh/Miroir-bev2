package com.miroir.domain.catalog;

import static com.miroir.domain.shared.Values.*;

import java.util.*;

public final class ProductPolicy {
    public record Normalized(Map<String, Object> value, List<String> errors) {}

    private ProductPolicy() {}

    public static double numberValue(Object x) {
        if (x == null || str(x).isBlank()) return 0;
        if (x instanceof Boolean b) return b ? 1 : 0;
        try {
            return Double.parseDouble(str(x));
        } catch (Exception e) {
            return Double.NaN;
        }
    }

    public static List<String> strings(Object raw) {
        return (raw instanceof List<?>
                        ? arr(raw)
                        : raw instanceof String ? Arrays.asList(str(raw).split(",")) : List.of())
                .stream().map(x -> str(x).trim()).filter(x -> !x.isBlank()).toList();
    }

    public static Normalized normalize(Map<String, Object> body, boolean partial) {
        Map<String, Object> out = m();
        List<String> errors = new ArrayList<>();
        if (!partial) {
            for (String key : List.of("name", "category", "description", "gender", "availability"))
                if (text(body, key).trim().isBlank()) errors.add(key + " is required.");
            if (!body.containsKey("price")) errors.add("price is required.");
        }
        for (String key :
                List.of("name", "category", "description", "fitType", "imageUrl", "imagePublicId"))
            if (body.containsKey(key)) out.put(key, text(body, key).trim());
        for (String key : List.of("colors", "sizes", "styleTags", "occasionTags"))
            if (body.containsKey(key)) out.put(key, strings(body.get(key)));
        if (body.containsKey("price")) {
            double n = numberValue(body.get("price"));
            if (!Double.isFinite(n) || n < 0) errors.add("price must be a non-negative number.");
            else out.put("price", n);
        }
        if (body.containsKey("variants")) {
            if (!(body.get("variants") instanceof List<?>))
                errors.add("variants must be an array.");
            else {
                List<Map<String, Object>> variants = new ArrayList<>();
                Set<String> ids = new HashSet<>(), skus = new HashSet<>();
                int index = 0;
                for (var input : docs(body.get("variants"))) {
                    String variantId = text(input, "id").trim();
                    if (variantId.isBlank()) variantId = id();
                    String sku = text(input, "sku").trim().toUpperCase(Locale.ROOT);
                    double quantity =
                            input.containsKey("stockQuantity")
                                    ? numberValue(input.get("stockQuantity"))
                                    : Double.NaN;
                    if (sku.isBlank()) errors.add("variants[" + index + "].sku is required.");
                    if (!Double.isFinite(quantity)
                            || quantity != Math.rint(quantity)
                            || quantity < 0)
                        errors.add(
                                "variants["
                                        + index
                                        + "].stockQuantity must be a non-negative integer.");
                    if (!ids.add(variantId)) errors.add("Duplicate variant id: " + variantId + ".");
                    if (!skus.add(sku)) errors.add("Duplicate SKU in product: " + sku + ".");
                    var v =
                            m(
                                    "id",
                                    variantId,
                                    "sku",
                                    sku,
                                    "color",
                                    text(input, "color").trim(),
                                    "size",
                                    text(input, "size").trim(),
                                    "stockQuantity",
                                    (long) quantity,
                                    "active",
                                    !Boolean.FALSE.equals(input.get("active")));
                    if (input.containsKey("costPrice")) {
                        Object raw = input.get("costPrice");
                        if (raw == null || "".equals(raw)) v.put("costPrice", null);
                        else {
                            double cost = numberValue(raw);
                            if (!Double.isFinite(cost)
                                    || cost < 0
                                    || cost != Math.rint(cost)
                                    || cost > 9007199254740991L)
                                errors.add(
                                        "variants["
                                                + index
                                                + "].costPrice must be a non-negative integer.");
                            v.put("costPrice", (long) cost);
                        }
                    }
                    var measures = m();
                    for (String k :
                            List.of(
                                    "chest",
                                    "waist",
                                    "hips",
                                    "shoulder",
                                    "length",
                                    "sleeveLength",
                                    "inseam",
                                    "outseam")) {
                        var source = obj(input.get("fitMeasurements"));
                        if (!source.containsKey(k) || "".equals(source.get(k))) continue;
                        double value = numberValue(source.get(k));
                        if (!Double.isFinite(value) || value <= 0)
                            errors.add(
                                    "variants["
                                            + index
                                            + "].fitMeasurements."
                                            + k
                                            + " must be a positive number.");
                        else measures.put(k, value);
                    }
                    if (!measures.isEmpty()) v.put("fitMeasurements", measures);
                    variants.add(v);
                    index++;
                }
                out.put("variants", variants);
            }
        }
        Map<String, List<String>> enums = new LinkedHashMap<>();
        enums.put("gender", List.of("female", "male", "unisex"));
        enums.put("fitCategory", List.of("top", "bottom", "dress", "outerwear"));
        enums.put("fitIntent", List.of("slim", "regular", "relaxed"));
        enums.put("availability", List.of("in_stock", "out_of_stock"));
        enums.put("status", List.of("draft", "published", "archived", "trashed"));
        for (var e : enums.entrySet()) {
            if (body.containsKey(e.getKey())) {
                String value = text(body, e.getKey());
                if (e.getKey().equals("fitCategory") && value.isBlank()) out.put(e.getKey(), "");
                else if (!e.getValue().contains(value))
                    errors.add(
                            e.getKey()
                                    + " must be one of: "
                                    + String.join(", ", e.getValue())
                                    + ".");
                else out.put(e.getKey(), value);
            }
        }
        if (!partial) {
            out.putIfAbsent("status", "draft");
            out.putIfAbsent("fitIntent", "regular");
        }
        if (!text(body, "imageUrl").isBlank()
                && !text(body, "imageUrl").matches("(?i)^https?://\\S+$"))
            errors.add("imageUrl must be a valid http(s) URL.");
        if (out.get("variants") instanceof List<?>) {
            var variants = docs(out.get("variants"));
            out.put(
                    "colors",
                    variants.stream()
                            .map(v -> text(v, "color"))
                            .filter(x -> !x.isBlank())
                            .distinct()
                            .toList());
            out.put(
                    "sizes",
                    variants.stream()
                            .map(v -> text(v, "size"))
                            .filter(x -> !x.isBlank())
                            .distinct()
                            .toList());
            out.put(
                    "availability",
                    variants.stream()
                                    .anyMatch(
                                            v ->
                                                    yes(v.get("active"))
                                                            && number(v.get("stockQuantity")) > 0)
                            ? "in_stock"
                            : "out_of_stock");
        }
        return new Normalized(out, errors);
    }
}
