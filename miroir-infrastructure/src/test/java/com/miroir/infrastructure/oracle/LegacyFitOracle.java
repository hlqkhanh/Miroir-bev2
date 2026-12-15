// Frozen baseline algorithm for differential tests only; never used by the runtime.
package com.miroir.infrastructure.oracle;

import com.miroir.domain.styling.FitPolicy;

import static com.miroir.domain.shared.Values.*;
import java.util.*;

/** Pure fit selection policy over compatibility snapshots; contains no persistence or framework. */
public final class LegacyFitOracle {
    private LegacyFitOracle() {}

    private static Map<String, Object> no(
            String status, String message, List<Map<String, Object>> zones) {
        return m(
                "dataStatus",
                status,
                "confidence",
                "low",
                "recommendedVariantId",
                null,
                "alternatives",
                List.of(),
                "zoneFits",
                zones,
                "message",
                message);
    }

    public static Map<String, Object> evaluate(
            Map<String, Object> user, Map<String, Object> product, Map<String, Object> b) {
        com.miroir.domain.shared.DomainViolation.require(
                at(user, "profile.fitConsentAt") != null,
                com.miroir.domain.shared.DomainViolation.Kind.CONFLICT,
                "Fit Finder requires your consent before using body measurements.");
        var profile = FitPolicy.profile(obj(user.get("profile")), obj(b.get("profileOverride")));
        String preference =
                java.util.Arrays.asList("slim", "regular", "relaxed")
                                .contains(b.get("fitPreference"))
                        ? text(b, "fitPreference")
                        : text(profile, "fitPreference").isBlank()
                                ? "regular"
                                : text(profile, "fitPreference");
        String status = FitPolicy.dataStatus(product);
        var sellable =
                docs(product.get("variants")).stream()
                        .filter(
                                v ->
                                        !Boolean.FALSE.equals(v.get("active"))
                                                && FitPolicy.positive(v.get("stockQuantity")) > 0)
                        .toList();
        if ("unavailable".equals(status) || sellable.isEmpty())
            return no(
                    "unavailable",
                    "Shop chưa có đủ dữ liệu để gợi ý size cho sản phẩm này.",
                    List.of());
        if ("estimated".equals(status)) {
            var ranked = FitPolicy.estimate(sellable, profile);
            if (ranked.isEmpty())
                return no("unavailable", "Cần chiều cao và cân nặng để ước tính size.", List.of());
            List<Map<String, Object>> alternatives = new ArrayList<>();
            for (int i = 1; i < Math.min(3, ranked.size()); i++)
                alternatives.add(
                        m(
                                "variantId",
                                ranked.get(i).get("id"),
                                "label",
                                i == 1 ? "Ôm hơn" : "Rộng hơn"));
            return m(
                    "dataStatus",
                    "estimated",
                    "confidence",
                    "low",
                    "recommendedVariantId",
                    ranked.getFirst().get("id"),
                    "alternatives",
                    alternatives,
                    "zoneFits",
                    List.of(),
                    "message",
                    "Đây là ước tính theo nhãn size, chiều cao và cân nặng; shop chưa cung cấp số đo"
                            + " garment.");
        }
        record Score(
                Map<String, Object> v,
                List<Map<String, Object>> zones,
                double score,
                boolean bad) {}
        List<Score> scores = new ArrayList<>();
        for (var v : sellable) {
            List<Map<String, Object>> zones = new ArrayList<>();
            for (String z : FitPolicy.zones(text(product, "fitCategory")))
                zones.add(
                        FitPolicy.zone(
                                FitPolicy.positive(at(v, "fitMeasurements." + z)),
                                FitPolicy.positive(
                                        at(
                                                profile,
                                                "measurements."
                                                        + ("chest".equals(z) ? "bust" : z))),
                                FitPolicy.target(preference, text(product, "fitIntent"), z),
                                z));
            boolean bad =
                    zones.stream()
                            .anyMatch(
                                    z ->
                                            java.util.Arrays.asList("tight", "insufficient_data")
                                                    .contains(z.get("status")));
            double score =
                    bad
                            ? -1000
                            : zones.stream()
                                    .mapToDouble(
                                            z ->
                                                    -Math.abs(
                                                            ((Number) z.get("ease")).doubleValue()
                                                                    - FitPolicy.target(
                                                                            preference,
                                                                            text(
                                                                                    product,
                                                                                    "fitIntent"),
                                                                            text(z, "zone"))))
                                    .sum();
            scores.add(new Score(v, zones, score, bad));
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
                                        m(
                                                "variantId",
                                                s.v().get("id"),
                                                "label",
                                                FitPolicy.size(s.v().get("size"))
                                                                < FitPolicy.size(
                                                                        best.v().get("size"))
                                                        ? "Ôm hơn"
                                                        : "Rộng hơn"))
                        .toList();
        return m(
                "dataStatus",
                "measured",
                "confidence",
                usable.size() > 1 && Math.abs(best.score() - usable.get(1).score()) < 4
                        ? "moderate"
                        : "high",
                "recommendedVariantId",
                best.v().get("id"),
                "alternatives",
                alternatives,
                "zoneFits",
                best.zones(),
                "message",
                "Size "
                        + (text(best.v(), "size").isBlank() ? "đề xuất" : best.v().get("size"))
                        + " phù hợp nhất với kiểu mặc "
                        + preference
                        + ".");
    }
}
