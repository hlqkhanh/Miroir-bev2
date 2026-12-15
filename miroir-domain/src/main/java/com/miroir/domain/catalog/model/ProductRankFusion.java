package com.miroir.domain.catalog.model;

import java.util.*;

public final class ProductRankFusion {
    private ProductRankFusion() {}

    public record Ranked(String id, double score) {}

    public static List<Ranked> fuse(List<String> text, List<String> image, int limit) {
        Map<String, Double> scores = new LinkedHashMap<>();
        for (List<String> ranking : List.of(text, image)) {
            List<String> distinct = ranking.stream().distinct().toList();
            for (int i = 0; i < distinct.size(); i++)
                scores.merge(distinct.get(i), 1.0 / (61 + i), Double::sum);
        }
        return scores.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(limit)
                .map(row -> new Ranked(row.getKey(), Math.min(1, row.getValue() * 30.5)))
                .toList();
    }
}
