package com.miroir.application.catalog.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record ProductEditCommand(
        String id,
        String shopId,
        String name,
        String category,
        String description,
        String gender,
        String availability,
        String fitType,
        String fitCategory,
        String fitIntent,
        String imageUrl,
        String imagePublicId,
        List<String> colors,
        List<String> sizes,
        List<String> styleTags,
        List<String> occasionTags,
        Double price,
        String status,
        List<VariantInput> variants) {
    public ProductEditCommand withVariants(List<VariantInput> values) {
        return new ProductEditCommand(
                id,
                shopId,
                name,
                category,
                description,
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
                values);
    }

    public static ProductEditCommand forStatus(String status) {
        return new ProductEditCommand(
                null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, status, null);
    }
}
