package com.miroir.application.styling.model;

import java.util.*;

/** Provider prompt context. Product/rule/review documents are retrieved snapshots. */
public record OutfitGenerationInput(
        OutfitRequest request,
        String userId,
        Map<String, Object> userMemory,
        List<Map<String, Object>> products,
        List<Map<String, Object>> reviews,
        List<Map<String, Object>> rules,
        List<String> correction) {
    public OutfitGenerationInput withCorrection(List<String> invalid) {
        return new OutfitGenerationInput(
                request, userId, userMemory, products, reviews, rules, List.copyOf(invalid));
    }
}
