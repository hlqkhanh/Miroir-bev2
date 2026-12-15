package com.miroir.application.catalog.model;

import com.miroir.domain.shared.Change;
import java.util.*;

/** Validated product attributes. This model never reconstructs a request Map. */
public record ProductChanges(
        Change<String> name,
        Change<String> category,
        Change<String> description,
        Change<String> material,
        Change<String> gender,
        Change<String> availability,
        Change<String> fitType,
        Change<String> fitCategory,
        Change<String> fitIntent,
        Change<String> imageUrl,
        Change<String> imagePublicId,
        Change<List<String>> colors,
        Change<List<String>> sizes,
        Change<List<String>> styleTags,
        Change<List<String>> occasionTags,
        Change<Double> price,
        Change<String> status,
        Change<List<Variant>> variants) {
    public static final class Builder {
        public Change<String> name = Change.unchanged();
        public Change<String> category = Change.unchanged();
        public Change<String> description = Change.unchanged();
        public Change<String> material = Change.unchanged();
        public Change<String> gender = Change.unchanged();
        public Change<String> availability = Change.unchanged();
        public Change<String> fitType = Change.unchanged();
        public Change<String> fitCategory = Change.unchanged();
        public Change<String> fitIntent = Change.unchanged();
        public Change<String> imageUrl = Change.unchanged();
        public Change<String> imagePublicId = Change.unchanged();
        public Change<List<String>> colors = Change.unchanged();
        public Change<List<String>> sizes = Change.unchanged();
        public Change<List<String>> styleTags = Change.unchanged();
        public Change<List<String>> occasionTags = Change.unchanged();
        public Change<Double> price = Change.unchanged();
        public Change<String> status = Change.unchanged();
        public Change<List<Variant>> variants = Change.unchanged();

        public ProductChanges build() {
            return new ProductChanges(
                    name,
                    category,
                    description,
                    material,
                    gender,
                    availability,
                    fitType,
                    fitCategory,
                    fitIntent,
                    imageUrl,
                    imagePublicId,
                    colors,
                    sizes,
                    styleTags,
                    occasionTags,
                    price,
                    status,
                    variants);
        }
    }

    public record Variant(
            String id,
            String sku,
            String color,
            String size,
            long stockQuantity,
            boolean active,
            Change<Long> costPrice,
            Measurements measurements) {
        public Variant withCost(Change<Long> cost) {
            return new Variant(id, sku, color, size, stockQuantity, active, cost, measurements);
        }
    }

    public record Measurements(
            Double chest,
            Double waist,
            Double hips,
            Double shoulder,
            Double length,
            Double sleeveLength,
            Double inseam,
            Double outseam) {}

    public ProductChanges adminCreationDefaults() {
        return new ProductChanges(
                name,
                category.specified() ? category : Change.set(""),
                description.specified() ? description : Change.set(""),
                material.specified() ? material : Change.set(""),
                gender.specified() ? gender : Change.set("unisex"),
                availability.specified() ? availability : Change.set("in_stock"),
                fitType.specified() ? fitType : Change.set(""),
                fitCategory,
                fitIntent,
                imageUrl.specified() ? imageUrl : Change.set(""),
                imagePublicId.specified() ? imagePublicId : Change.set(""),
                colors.specified() ? colors : Change.set(List.of()),
                sizes.specified() ? sizes : Change.set(List.of()),
                styleTags.specified() ? styleTags : Change.set(List.of()),
                occasionTags.specified() ? occasionTags : Change.set(List.of()),
                price,
                status.specified() ? status : Change.set("draft"),
                variants);
    }

    public ProductChanges withVariants(List<Variant> lines) {
        return new ProductChanges(
                name,
                category,
                description,
                material,
                gender,
                availability,
                fitType,
                fitCategory,
                fitIntent,
                imageUrl,
                imagePublicId,
                colors,
                sizes,
                styleTags,
                occasionTags,
                price,
                status,
                Change.set(List.copyOf(lines)));
    }
}
