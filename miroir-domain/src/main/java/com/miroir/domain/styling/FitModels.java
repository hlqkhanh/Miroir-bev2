package com.miroir.domain.styling;

import java.util.*;

public final class FitModels {
    private FitModels() {}

    public record Measurements(
            double height, double weight, double bust, double waist, double hips, double shoulder) {
        public double zone(String zone) {
            return switch (zone) {
                case "chest" -> bust;
                case "waist" -> waist;
                case "hips" -> hips;
                case "shoulder" -> shoulder;
                default -> 0;
            };
        }
    }

    public record Profile(boolean consent, String preference, Measurements measurements) {}

    public record Garment(double chest, double waist, double hips, double shoulder) {
        public double zone(String zone) {
            return switch (zone) {
                case "chest" -> chest;
                case "waist" -> waist;
                case "hips" -> hips;
                case "shoulder" -> shoulder;
                default -> 0;
            };
        }
    }

    public record Variant(String id, String size, boolean active, double stock, Garment garment) {}

    public record Product(String category, String intent, List<Variant> variants) {
        public Product {
            variants = List.copyOf(variants);
        }
    }

    public record Zone(String zone, String status, Double ease) {}

    public record Alternative(String variantId, String label) {}

    public record Recommendation(
            String dataStatus,
            String confidence,
            String recommendedVariantId,
            List<Alternative> alternatives,
            List<Zone> zoneFits,
            String message) {}
}
