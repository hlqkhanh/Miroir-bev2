package com.miroir.application.catalog.command;

import com.miroir.application.shared.command.MeasurementsInput;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record VariantInput(
        String id,
        String sku,
        String color,
        String size,
        Double stockQuantity,
        Boolean active,
        Double costPrice,
        MeasurementsInput fitMeasurements) {
    public static VariantInput empty() {
        return new VariantInput(null, null, null, null, null, null, null, null);
    }

    public VariantInput overlay(VariantInput patch) {
        return new VariantInput(
                patch.id() != null ? patch.id() : id,
                patch.sku() != null ? patch.sku() : sku,
                patch.color() != null ? patch.color() : color,
                patch.size() != null ? patch.size() : size,
                patch.stockQuantity() != null ? patch.stockQuantity() : stockQuantity,
                patch.active() != null ? patch.active() : active,
                patch.costPrice() != null ? patch.costPrice() : costPrice,
                patch.fitMeasurements() != null ? patch.fitMeasurements() : fitMeasurements);
    }
}
