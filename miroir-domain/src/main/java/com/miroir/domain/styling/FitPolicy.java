package com.miroir.domain.styling;

import static com.miroir.domain.shared.Values.*;

import com.miroir.domain.catalog.ProductPolicy;
import java.util.*;

public final class FitPolicy {
    private FitPolicy() {}

    public static final List<String> SIZES =
            List.of("XXS", "XS", "S", "M", "L", "XL", "XXL", "3XL", "4XL");
    public static final List<String> TOP = List.of("chest", "waist", "hips", "shoulder");

    public static List<String> zones(String category) {
        return "bottom".equals(category)
                ? List.of("waist", "hips")
                : java.util.Arrays.asList("top", "dress", "outerwear").contains(category)
                        ? TOP
                        : List.of();
    }

    public static double positive(Object value) {
        double n = ProductPolicy.numberValue(value);
        return Double.isFinite(n) && n > 0 ? n : 0;
    }

    public static int size(Object value) {
        return SIZES.indexOf(str(value).trim().toUpperCase(Locale.ROOT));
    }

    public static String dataStatus(Map<String, Object> p) {
        var zones = zones(text(p, "fitCategory"));
        if (zones.isEmpty()) return "unavailable";
        var variants = docs(p.get("variants"));
        if (variants.stream()
                .anyMatch(
                        v ->
                                !Boolean.FALSE.equals(v.get("active"))
                                        && zones.stream()
                                                .allMatch(
                                                        z ->
                                                                positive(
                                                                                at(
                                                                                        v,
                                                                                        "fitMeasurements."
                                                                                                + z))
                                                                        > 0))) return "measured";
        return variants.stream().anyMatch(v -> size(v.get("size")) >= 0)
                ? "estimated"
                : "unavailable";
    }

    public static double target(String preference, String intent, String zone) {
        int index = TOP.indexOf(zone);
        double[] base =
                switch (preference) {
                    case "slim" -> new double[] {6, 4, 5, .5};
                    case "relaxed" -> new double[] {18, 14, 15, 3};
                    default -> new double[] {12, 8, 9, 1.5};
                };
        double offset = "slim".equals(intent) ? -3 : "relaxed".equals(intent) ? 4 : 0;
        return Math.max(0, base[index] + ("shoulder".equals(zone) ? offset / 4 : offset));
    }

    public static Map<String, Object> zone(
            double garment, double body, double target, String zone) {
        if (garment == 0 || body == 0)
            return m("zone", zone, "status", "insufficient_data", "ease", null);
        double
                ease =
                        java.math.BigDecimal.valueOf(garment - body)
                                .setScale(1, java.math.RoundingMode.HALF_UP)
                                .doubleValue(),
                tolerance = "shoulder".equals(zone) ? 1.5 : 4;
        return m(
                "zone",
                zone,
                "ease",
                ease,
                "status",
                ease < Math.max(0, target - tolerance)
                        ? "tight"
                        : ease > target + tolerance ? "relaxed" : "regular");
    }

    public static Map<String, Object> profile(
            Map<String, Object> profile, Map<String, Object> override) {
        var result = copy(profile);
        result.putAll(override);
        var measurements = copy(obj(profile.get("measurements")));
        measurements.putAll(obj(override.get("measurements")));
        for (String k : List.of("height", "weight", "bust", "waist", "hips", "shoulder"))
            if (override.containsKey(k)) measurements.put(k, override.get(k));
        result.put("measurements", measurements);
        return result;
    }

    public static List<Map<String, Object>> estimate(
            List<Map<String, Object>> variants, Map<String, Object> profile) {
        double height = positive(at(profile, "measurements.height")),
                weight = positive(at(profile, "measurements.weight"));
        if (height == 0 || weight == 0) return List.of();
        double bmi = weight / Math.pow(height / 100, 2);
        int target = bmi < 18.5 ? 1 : bmi < 23 ? 2 : bmi < 25 ? 3 : bmi < 30 ? 4 : 5;
        return variants.stream()
                .filter(v -> size(v.get("size")) >= 0)
                .sorted(Comparator.comparingInt(v -> Math.abs(size(v.get("size")) - target)))
                .toList();
    }
}
