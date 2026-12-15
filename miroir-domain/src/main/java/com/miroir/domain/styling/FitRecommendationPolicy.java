package com.miroir.domain.styling;

import static com.miroir.domain.styling.FitModels.*;
import java.util.*;

/** Pure fit algorithm over typed profile/product snapshots. */
public final class FitRecommendationPolicy {
    private FitRecommendationPolicy() {}

    private static Recommendation no(String status, String message, List<Zone> zones) {
        return new Recommendation(status, "low", null, List.of(), zones, message);
    }

    private static Zone zone(double garment, double body, double target, String zone) {
        if (garment == 0 || body == 0) return new Zone(zone, "insufficient_data", null);
        double ease =
                java.math.BigDecimal.valueOf(garment - body)
                        .setScale(1, java.math.RoundingMode.HALF_UP)
                        .doubleValue();
        double tolerance = "shoulder".equals(zone) ? 1.5 : 4;
        return new Zone(
                zone,
                ease < Math.max(0, target - tolerance)
                        ? "tight"
                        : ease > target + tolerance ? "relaxed" : "regular",
                ease);
    }

    public static Recommendation evaluate(
            Profile profile, Product product, String requestedPreference) {
        com.miroir.domain.shared.DomainViolation.require(
                profile.consent(),
                com.miroir.domain.shared.DomainViolation.Kind.CONFLICT,
                "Fit Finder requires your consent before using body measurements.");
        String preference =
                List.of("slim", "regular", "relaxed").contains(requestedPreference)
                        ? requestedPreference
                        : profile.preference().isBlank() ? "regular" : profile.preference();
        var areas = FitPolicy.zones(product.category());
        String status =
                areas.isEmpty()
                        ? "unavailable"
                        : product.variants().stream()
                                        .anyMatch(
                                                v ->
                                                        v.active()
                                                                && areas.stream()
                                                                        .allMatch(
                                                                                z ->
                                                                                        v.garment()
                                                                                                        .zone(
                                                                                                                z)
                                                                                                > 0))
                                ? "measured"
                                : product.variants().stream()
                                                .anyMatch(v -> FitPolicy.size(v.size()) >= 0)
                                        ? "estimated"
                                        : "unavailable";
        var sellable =
                product.variants().stream().filter(v -> v.active() && v.stock() > 0).toList();
        if ("unavailable".equals(status) || sellable.isEmpty())
            return no(
                    "unavailable",
                    "Shop chưa có đủ dữ liệu để gợi ý size cho sản phẩm này.",
                    List.of());
        if ("estimated".equals(status)) {
            double height = profile.measurements().height(),
                    weight = profile.measurements().weight();
            if (height == 0 || weight == 0)
                return no("unavailable", "Cần chiều cao và cân nặng để ước tính size.", List.of());
            double bmi = weight / Math.pow(height / 100, 2);
            int target = bmi < 18.5 ? 1 : bmi < 23 ? 2 : bmi < 25 ? 3 : bmi < 30 ? 4 : 5;
            var ranked =
                    sellable.stream()
                            .filter(v -> FitPolicy.size(v.size()) >= 0)
                            .sorted(
                                    Comparator.comparingInt(
                                            v -> Math.abs(FitPolicy.size(v.size()) - target)))
                            .toList();
            if (ranked.isEmpty())
                return no("unavailable", "Cần chiều cao và cân nặng để ước tính size.", List.of());
            var alternatives = new ArrayList<Alternative>();
            for (int i = 1; i < Math.min(3, ranked.size()); i++)
                alternatives.add(
                        new Alternative(ranked.get(i).id(), i == 1 ? "Ôm hơn" : "Rộng hơn"));
            return new Recommendation(
                    "estimated",
                    "low",
                    ranked.getFirst().id(),
                    alternatives,
                    List.of(),
                    "Đây là ước tính theo nhãn size, chiều cao và cân nặng; shop chưa cung cấp số đo garment.");
        }
        record Score(Variant variant, List<Zone> zones, double score, boolean bad) {}
        var scores = new ArrayList<Score>();
        for (var variant : sellable) {
            var zones =
                    areas.stream()
                            .map(
                                    z ->
                                            zone(
                                                    variant.garment().zone(z),
                                                    profile.measurements().zone(z),
                                                    FitPolicy.target(
                                                            preference, product.intent(), z),
                                                    z))
                            .toList();
            boolean bad =
                    zones.stream()
                            .anyMatch(
                                    z ->
                                            List.of("tight", "insufficient_data")
                                                    .contains(z.status()));
            double score =
                    bad
                            ? -1000
                            : zones.stream()
                                    .mapToDouble(
                                            z ->
                                                    -Math.abs(
                                                            z.ease()
                                                                    - FitPolicy.target(
                                                                            preference,
                                                                            product.intent(),
                                                                            z.zone())))
                                    .sum();
            scores.add(new Score(variant, zones, score, bad));
        }
        scores.sort(Comparator.comparingDouble(Score::score).reversed());
        var usable = scores.stream().filter(s -> !s.bad()).toList();
        if (usable.isEmpty())
            return no(
                    "measured",
                    "Không có size nào đạt mức vừa vặn an toàn theo số đo đã nhập.",
                    scores.isEmpty() ? List.of() : scores.getFirst().zones());
        var best = usable.getFirst();
        var alternatives =
                usable.stream()
                        .skip(1)
                        .limit(2)
                        .map(
                                s ->
                                        new Alternative(
                                                s.variant().id(),
                                                FitPolicy.size(s.variant().size())
                                                                < FitPolicy.size(
                                                                        best.variant().size())
                                                        ? "Ôm hơn"
                                                        : "Rộng hơn"))
                        .toList();
        return new Recommendation(
                "measured",
                usable.size() > 1 && Math.abs(best.score() - usable.get(1).score()) < 4
                        ? "moderate"
                        : "high",
                best.variant().id(),
                alternatives,
                best.zones(),
                "Size "
                        + (best.variant().size().isBlank() ? "đề xuất" : best.variant().size())
                        + " phù hợp nhất với kiểu mặc "
                        + preference
                        + ".");
    }
}
