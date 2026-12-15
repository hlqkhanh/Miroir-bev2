package com.miroir.application.catalog;

import static com.miroir.domain.shared.Values.str;

import com.miroir.application.catalog.command.*;
import com.miroir.application.catalog.model.ProductChanges;
import com.miroir.application.shared.command.MeasurementsInput;
import com.miroir.domain.shared.Change;

import java.util.*;
import java.util.function.Consumer;

/** Validate typed product edits. Null leaves a field unchanged; explicit empty values remain supplied. */
public final class ProductInputNormalizer {
    private ProductInputNormalizer() {}

    public record Result(ProductChanges changes, List<String> errors) {}

    private record Required(String name, String value) {}

    private static Change<String> text(String value) {
        return value == null ? Change.unchanged() : Change.set(value.trim());
    }

    private static Change<List<String>> tags(List<String> values) {
        return values == null
                ? Change.unchanged()
                : Change.set(
                        values.stream()
                                .filter(Objects::nonNull)
                                .map(String::trim)
                                .filter(value -> !value.isEmpty())
                                .toList());
    }

    private static void enumeration(
            String value,
            String name,
            List<String> allowed,
            boolean allowEmpty,
            Consumer<Change<String>> accept,
            List<String> errors) {
        if (value == null) return;
        if (allowEmpty && value.isBlank()) accept.accept(Change.set(""));
        else if (allowed.contains(value)) accept.accept(Change.set(value));
        else errors.add(name + " must be one of: " + String.join(", ", allowed) + ".");
    }

    public static Result normalize(ProductEditCommand input, boolean partial, boolean admin) {
        var out = new ProductChanges.Builder();
        var errors = new ArrayList<String>();
        if (partial && input.name() != null && input.name().isBlank())
            errors.add("name is required.");
        if (partial && input.category() != null && input.category().isBlank())
            errors.add("category is required.");
        if (!partial) {
            var required =
                    admin
                            ? List.of(new Required("name", input.name()))
                            : List.of(
                                    new Required("name", input.name()),
                                    new Required("category", input.category()),
                                    new Required("description", input.description()),
                                    new Required("gender", input.gender()),
                                    new Required("availability", input.availability()));
            for (var field : required)
                if (field.value() == null || field.value().isBlank())
                    errors.add(field.name() + " is required.");
            if (input.price() == null) errors.add("price is required.");
        }
        out.name = text(input.name());
        out.category = text(input.category());
        out.description = text(input.description());
        out.fitType = text(input.fitType());
        out.imageUrl = text(input.imageUrl());
        out.imagePublicId = text(input.imagePublicId());
        out.colors = tags(input.colors());
        out.sizes = tags(input.sizes());
        out.styleTags = tags(input.styleTags());
        out.occasionTags = tags(input.occasionTags());
        if (input.price() != null) {
            if (!Double.isFinite(input.price()) || input.price() < 0)
                errors.add("price must be a non-negative number.");
            else out.price = Change.set(input.price());
        }
        if (!admin && input.variants() != null) {
            var variants = new ArrayList<ProductChanges.Variant>();
            var ids = new HashSet<String>();
            var skus = new HashSet<String>();
            int index = 0;
            for (var variant : input.variants()) {
                if (variant == null) {
                    errors.add("variants[" + index + "] must be an object.");
                    index++;
                    continue;
                }
                String id = str(variant.id()).trim();
                if (id.isBlank()) id = com.miroir.domain.shared.Values.id();
                String sku = str(variant.sku()).trim().toUpperCase(Locale.ROOT);
                Double stock = variant.stockQuantity();
                if (sku.isBlank()) errors.add("variants[" + index + "].sku is required.");
                if (stock == null
                        || !Double.isFinite(stock)
                        || stock != Math.rint(stock)
                        || stock < 0)
                    errors.add(
                            "variants["
                                    + index
                                    + "].stockQuantity must be a non-negative integer.");
                if (!ids.add(id)) errors.add("Duplicate variant id: " + id + ".");
                if (!skus.add(sku)) errors.add("Duplicate SKU in product: " + sku + ".");
                Change<Long> cost = Change.unchanged();
                if (variant.costPrice() != null) {
                    double value = variant.costPrice();
                    if (!Double.isFinite(value)
                            || value < 0
                            || value != Math.rint(value)
                            || value > 9007199254740991L)
                        errors.add(
                                "variants["
                                        + index
                                        + "].costPrice must be a non-negative integer.");
                    cost = Change.set((long) value);
                }
                var m =
                        Objects.requireNonNullElseGet(
                                variant.fitMeasurements(), MeasurementsInput::empty);
                var measures =
                        new ProductChanges.Measurements(
                                measurement(m.chest(), index, "chest", errors),
                                        measurement(m.waist(), index, "waist", errors),
                                measurement(m.hips(), index, "hips", errors),
                                        measurement(m.shoulder(), index, "shoulder", errors),
                                measurement(m.length(), index, "length", errors),
                                        measurement(
                                                m.sleeveLength(), index, "sleeveLength", errors),
                                measurement(m.inseam(), index, "inseam", errors),
                                        measurement(m.outseam(), index, "outseam", errors));
                variants.add(
                        new ProductChanges.Variant(
                                id,
                                sku,
                                str(variant.color()).trim(),
                                str(variant.size()).trim(),
                                stock == null ? 0 : stock.longValue(),
                                !Boolean.FALSE.equals(variant.active()),
                                cost,
                                measures));
                index++;
            }
            out.variants = Change.set(List.copyOf(variants));
        }
        enumeration(
                input.gender(),
                "gender",
                List.of("female", "male", "unisex"),
                false,
                value -> out.gender = value,
                errors);
        if (!admin) {
            enumeration(
                    input.fitCategory(),
                    "fitCategory",
                    List.of("top", "bottom", "dress", "outerwear"),
                    true,
                    value -> out.fitCategory = value,
                    errors);
            enumeration(
                    input.fitIntent(),
                    "fitIntent",
                    List.of("slim", "regular", "relaxed"),
                    false,
                    value -> out.fitIntent = value,
                    errors);
        }
        enumeration(
                input.availability(),
                "availability",
                List.of("in_stock", "out_of_stock"),
                false,
                value -> out.availability = value,
                errors);
        enumeration(
                input.status(),
                "status",
                List.of("draft", "published", "archived", "trashed"),
                false,
                value -> out.status = value,
                errors);
        if (!partial && !admin) {
            if (!out.status.specified()) out.status = Change.set("draft");
            if (!out.fitIntent.specified()) out.fitIntent = Change.set("regular");
        }
        String image =
                admin && out.imageUrl.specified() ? out.imageUrl.value() : str(input.imageUrl());
        if (!image.isBlank() && !image.matches("(?i)^https?://\\S+$"))
            errors.add("imageUrl must be a valid http(s) URL.");
        if (out.variants.specified()) {
            out.colors =
                    Change.set(
                            out.variants.value().stream()
                                    .map(ProductChanges.Variant::color)
                                    .filter(value -> !value.isBlank())
                                    .distinct()
                                    .toList());
            out.sizes =
                    Change.set(
                            out.variants.value().stream()
                                    .map(ProductChanges.Variant::size)
                                    .filter(value -> !value.isBlank())
                                    .distinct()
                                    .toList());
            out.availability =
                    Change.set(
                            out.variants.value().stream()
                                            .anyMatch(
                                                    value ->
                                                            value.active()
                                                                    && value.stockQuantity() > 0)
                                    ? "in_stock"
                                    : "out_of_stock");
        }
        return new Result(out.build(), List.copyOf(errors));
    }

    private static Double measurement(Double value, int index, String name, List<String> errors) {
        if (value == null) return null;
        if (!Double.isFinite(value) || value <= 0) {
            errors.add(
                    "variants["
                            + index
                            + "].fitMeasurements."
                            + name
                            + " must be a positive number.");
            return null;
        }
        return value;
    }
}
