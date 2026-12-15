package com.miroir.infrastructure;

import static com.miroir.domain.shared.Values.*;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.shared.*;
import com.miroir.application.styling.FitSupport;
import com.miroir.domain.shared.DomainViolation;
import com.miroir.infrastructure.json.JacksonJsonAdapter;
import com.miroir.infrastructure.oracle.LegacyFitOracle;

import org.junit.jupiter.api.*;

import java.util.*;
import java.util.stream.*;

class TypedFitAlgorithmParityTest {
    private static Map<String, Object> withoutNulls(Map<String, Object> input) {
        var result = new LinkedHashMap<String, Object>();
        input.forEach(
                (key, value) -> {
                    if (value != null)
                        result.put(
                                key,
                                value instanceof Map<?, ?> nested
                                        ? withoutNulls(com.miroir.domain.shared.Values.obj(nested))
                                        : value);
                });
        return result;
    }

    private record Example(
            String name, Map<String, Object> product, Map<String, Object> body, boolean consent) {}

    private static Map<String, Object> variant(String id, String size, double width) {
        return m(
                "id",
                id,
                "size",
                size,
                "active",
                true,
                "stockQuantity",
                2,
                "fitMeasurements",
                m(
                        "chest",
                        100 + width,
                        "waist",
                        90 + width,
                        "hips",
                        105 + width,
                        "shoulder",
                        44 + width / 4));
    }

    private static Map<String, Object> product(
            String category, List<Map<String, Object>> variants) {
        return m(
                "id",
                "p",
                "status",
                "published",
                "fitCategory",
                category,
                "fitIntent",
                "regular",
                "variants",
                variants);
    }

    private record Snapshots(Map<String, Object> user, Map<String, Object> product)
            implements ReadStore {
        public Map<String, Object> one(String collection, Map<String, Object> filter) {
            var source =
                    "users".equals(collection)
                            ? user
                            : "products".equals(collection) ? product : null;
            return source != null && Objects.equals(source.get("id"), filter.get("id"))
                    ? source
                    : null;
        }

        public List<Map<String, Object>> find(
                String c, Map<String, Object> f, Map<String, Object> s, int skip, int limit) {
            throw new UnsupportedOperationException();
        }

        public long count(String c, Map<String, Object> f) {
            throw new UnsupportedOperationException();
        }

        public List<Map<String, Object>> aggregate(String c, List<Map<String, Object>> p) {
            throw new UnsupportedOperationException();
        }
    }

    @TestFactory
    Stream<DynamicTest> typedFitMatchesBaselineAcrossMeasuredEstimatedOverridesAndConsent() {
        var measured = product("top", List.of(variant("small", "S", 0), variant("large", "L", 4)));
        var estimated =
                product(
                        "top",
                        List.of(
                                m("id", "s", "size", "S", "active", true, "stockQuantity", 2),
                                m("id", "m", "size", "M", "active", true, "stockQuantity", 2),
                                m("id", "l", "size", "L", "active", true, "stockQuantity", 2)));
        var examples = new ArrayList<Example>();
        for (var source : List.of(measured, estimated)) {
            String prefix = source == measured ? "measured" : "estimated";
            for (String preference : List.of("", "slim", "regular", "relaxed", "invalid"))
                examples.add(
                        new Example(
                                prefix + " preference " + preference,
                                source,
                                m("fitPreference", preference),
                                true));
            examples.add(new Example(prefix + " no consent", source, m(), false));
            examples.add(
                    new Example(
                            prefix + " nested override",
                            source,
                            m(
                                    "profileOverride",
                                    m("measurements", m("height", 180, "weight", 90, "bust", 99))),
                            true));
            examples.add(
                    new Example(
                            prefix + " explicit null override",
                            source,
                            m("profileOverride", m("bust", null, "height", null)),
                            true));
            examples.add(
                    new Example(
                            prefix + " root override wins",
                            source,
                            m(
                                    "profileOverride",
                                    m(
                                            "height",
                                            170,
                                            "weight",
                                            60,
                                            "measurements",
                                            m("height", 0, "weight", 0))),
                            true));
            examples.add(
                    new Example(
                            prefix + " invalid profile preference",
                            source,
                            m("profileOverride", m("fitPreference", "custom")),
                            true));
            examples.add(
                    new Example(
                            prefix + " malformed override",
                            source,
                            m("profileOverride", false),
                            true));
        }
        examples.add(
                new Example(
                        "unknown category",
                        product("unknown", List.of(variant("v", "M", 0))),
                        m(),
                        true));
        examples.add(new Example("empty variants", product("top", List.of()), m(), true));
        var out = variant("o", "M", 0);
        out.put("stockQuantity", 0);
        examples.add(new Example("zero stock", product("top", List.of(out)), m(), true));
        var inactive = variant("o", "M", 0);
        inactive.put("active", false);
        examples.add(new Example("inactive", product("top", List.of(inactive)), m(), true));
        examples.add(
                new Example(
                        "unsafe garments",
                        product("dress", List.of(variant("tight", "M", -50))),
                        m(),
                        true));
        examples.add(
                new Example(
                        "bottom zones",
                        product("bottom", List.of(variant("v", "M", 0))),
                        m(),
                        true));
        return examples.stream()
                .map(
                        example ->
                                DynamicTest.dynamicTest(
                                        example.name(),
                                        () -> {
                                            var user =
                                                    m(
                                                            "id",
                                                            "u",
                                                            "profile",
                                                            m(
                                                                    "fitConsentAt",
                                                                    example.consent()
                                                                            ? new Date(0)
                                                                            : null,
                                                                    "fitPreference",
                                                                    "regular",
                                                                    "measurements",
                                                                    m(
                                                                            "height",
                                                                            170,
                                                                            "weight",
                                                                            60,
                                                                            "bust",
                                                                            90,
                                                                            "waist",
                                                                            75,
                                                                            "hips",
                                                                            90,
                                                                            "shoulder",
                                                                            40)));
                                            var body = withoutNulls(example.body());
                                            body.put("productId", "p");
                                            var support =
                                                    new FitSupport(
                                                            new Snapshots(user, example.product()),
                                                            null);
                                            if (!example.consent()) {
                                                var before =
                                                        assertThrows(
                                                                DomainViolation.class,
                                                                () ->
                                                                        LegacyFitOracle.evaluate(
                                                                                user,
                                                                                example.product(),
                                                                                body));
                                                var after =
                                                        assertThrows(
                                                                ApiFailure.class,
                                                                () ->
                                                                        support.recommend(
                                                                                "u",
                                                                                com.miroir
                                                                                        .application
                                                                                        .shared
                                                                                        .input
                                                                                        .SnapshotInputReaders
                                                                                        .readFitRecommendationCommand(
                                                                                                body)));
                                                assertEquals(409, after.status());
                                                assertEquals(
                                                        before.getMessage(), after.getMessage());
                                                return;
                                            }
                                            var expected =
                                                    LegacyFitOracle.evaluate(
                                                            user, example.product(), body);
                                            var result =
                                                    support.recommend(
                                                            "u",
                                                            com.miroir.application.shared.input
                                                                    .SnapshotInputReaders
                                                                    .readFitRecommendationCommand(
                                                                            body));
                                            var json = new JacksonJsonAdapter();
                                            assertEquals(
                                                    expected, json.decode(json.encode(result)));
                                        }));
    }
}
