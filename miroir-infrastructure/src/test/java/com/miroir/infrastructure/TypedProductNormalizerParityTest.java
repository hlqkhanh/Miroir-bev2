package com.miroir.infrastructure;

import static com.miroir.domain.shared.Values.*;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.catalog.ProductInputNormalizer;
import com.miroir.application.catalog.command.ProductEditCommand;
import com.miroir.domain.catalog.*;
import com.miroir.infrastructure.mongo.catalog.ProductChangesMapper;

import org.junit.jupiter.api.*;

import java.util.*;
import java.util.stream.*;

class TypedProductNormalizerParityTest {
    // The oracle checks business rules on typed input; invalid JSON shapes are covered at the DTO
    // boundary.
    private static Object typedWire(Object value) throws Exception {
        if (value == null) return null;
        if (value instanceof List<?> list) {
            var result = new ArrayList<Object>();
            for (var item : list) result.add(typedWire(item));
            return result;
        }
        if (value.getClass().isRecord()) {
            var result = new LinkedHashMap<String, Object>();
            for (var field : value.getClass().getRecordComponents()) {
                var item = field.getAccessor().invoke(value);
                if (item != null) result.put(field.getName(), typedWire(item));
            }
            return result;
        }
        return value;
    }

    private static List<String> updatedErrors(
            List<String> legacy, Map<String, Object> wire, boolean partial) {
        var errors = new ArrayList<String>();
        if (partial)
            for (String field : List.of("name", "category"))
                if (wire.containsKey(field) && text(wire, field).isBlank())
                    errors.add(field + " is required.");
        errors.addAll(legacy);
        return errors;
    }

    private record Input(String name, Map<String, Object> json) {}

    private static Map<String, Object> variant(Object... extra) {
        var result =
                m("id", "v", "sku", " SKU ", "stockQuantity", 2, "color", " Blue ", "size", "M");
        result.putAll(m(extra));
        return result;
    }

    private static Object canonical(Object value) {
        if (value instanceof String s && s.matches("[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}"))
            return "<generated-id>";
        if (value instanceof Map<?, ?> map) {
            var result = new LinkedHashMap<String, Object>();
            map.forEach((key, item) -> result.put(String.valueOf(key), canonical(item)));
            return result;
        }
        if (value instanceof List<?> list)
            return list.stream().map(TypedProductNormalizerParityTest::canonical).toList();
        return value;
    }

    @TestFactory
    Stream<DynamicTest> typedNormalizationMatchesExistingRulesForEveryDeclaredField() {
        List<Input> cases = new ArrayList<>();
        cases.add(new Input("empty", m()));
        cases.add(
                new Input(
                        "complete",
                        m(
                                "name",
                                " Shirt ",
                                "category",
                                " Top ",
                                "description",
                                " Description ",
                                "price",
                                123456.75,
                                "gender",
                                "unisex",
                                "availability",
                                "in_stock")));
        for (var value :
                Arrays.asList(
                        null,
                        "",
                        " ",
                        "bad",
                        "12.5",
                        12.5,
                        true,
                        false,
                        -1,
                        Double.POSITIVE_INFINITY))
            cases.add(new Input("price " + value, m("price", value)));
        cases.add(new Input("variants object", m("variants", m())));
        cases.add(new Input("variants empty", m("variants", List.of())));
        cases.add(new Input("variants nonobject", m("variants", Arrays.asList((Object) null))));
        cases.add(
                new Input(
                        "variants generated IDs",
                        m(
                                "variants",
                                List.of(
                                        m("sku", "A", "stockQuantity", 1),
                                        m("sku", "B", "stockQuantity", 2)))));
        cases.add(new Input("duplicate variants", m("variants", List.of(variant(), variant()))));
        for (var value : Arrays.asList(null, "", " ", 0, -1, 0.5, "bad", true, 9007199254740992d))
            cases.add(
                    new Input(
                            "cost " + value, m("variants", List.of(variant("costPrice", value)))));
        for (var value : Arrays.asList(null, "", " ", 0, -1, 1.5, "bad", true))
            cases.add(
                    new Input(
                            "stock " + value,
                            m("variants", List.of(variant("stockQuantity", value)))));
        for (var value : Arrays.asList(null, "", " ", 0, -1, 50.5, "bad", true))
            cases.add(
                    new Input(
                            "measure " + value,
                            m(
                                    "variants",
                                    List.of(
                                            variant(
                                                    "fitMeasurements",
                                                    m("chest", value, "unknown", 99))))));
        cases.add(
                new Input(
                        "array fields",
                        m(
                                "colors",
                                "blue, red",
                                "sizes",
                                Arrays.asList("M", null, " L "),
                                "styleTags",
                                true,
                                "occasionTags",
                                List.of("Office", " Casual "))));
        cases.add(
                new Input(
                        "variant derived fields",
                        m(
                                "colors",
                                List.of("Ignored"),
                                "availability",
                                "in_stock",
                                "variants",
                                List.of(variant("active", false)))));
        cases.add(
                new Input(
                        "invalid enums",
                        m(
                                "gender",
                                null,
                                "fitCategory",
                                "other",
                                "fitIntent",
                                false,
                                "availability",
                                "bad",
                                "status",
                                true)));
        cases.add(
                new Input(
                        "valid enums",
                        m(
                                "gender",
                                "female",
                                "fitCategory",
                                "top",
                                "fitIntent",
                                "slim",
                                "availability",
                                "out_of_stock",
                                "status",
                                "published")));
        cases.add(new Input("empty category", m("fitCategory", null)));
        cases.add(new Input("image whitespace", m("imageUrl", " https://example.test/image.png ")));
        cases.add(new Input("image invalid", m("imageUrl", "javascript:bad")));
        var declared =
                Arrays.stream(ProductEditCommand.class.getRecordComponents())
                        .map(java.lang.reflect.RecordComponent::getName)
                        .collect(Collectors.toSet());
        return cases.stream()
                .flatMap(
                        input ->
                                Stream.of(false, true)
                                        .flatMap(
                                                partial ->
                                                        Stream.of(false, true)
                                                                .map(
                                                                        admin ->
                                                                                DynamicTest
                                                                                        .dynamicTest(
                                                                                                input
                                                                                                                .name()
                                                                                                        + " partial="
                                                                                                        + partial
                                                                                                        + " admin="
                                                                                                        + admin,
                                                                                                () -> {
                                                                                                    var
                                                                                                            wire =
                                                                                                                    new LinkedHashMap<
                                                                                                                            String,
                                                                                                                            Object>();
                                                                                                    input.json()
                                                                                                            .forEach(
                                                                                                                    (key,
                                                                                                                            value) -> {
                                                                                                                        if (declared
                                                                                                                                .contains(
                                                                                                                                        key))
                                                                                                                            wire
                                                                                                                                    .put(
                                                                                                                                            key,
                                                                                                                                            value);
                                                                                                                    });
                                                                                                    @SuppressWarnings(
                                                                                                            "unchecked")
                                                                                                    var
                                                                                                            businessInput =
                                                                                                                    (Map<
                                                                                                                                    String,
                                                                                                                                    Object>)
                                                                                                                            typedWire(
                                                                                                                                    com
                                                                                                                                            .miroir
                                                                                                                                            .application
                                                                                                                                            .shared
                                                                                                                                            .input
                                                                                                                                            .SnapshotInputReaders
                                                                                                                                            .readProductEditCommand(
                                                                                                                                                    wire));
                                                                                                    var
                                                                                                            expected =
                                                                                                                    admin
                                                                                                                            ? AdminProductPolicy
                                                                                                                                    .normalize(
                                                                                                                                            businessInput,
                                                                                                                                            partial)
                                                                                                                            : ProductPolicy
                                                                                                                                    .normalize(
                                                                                                                                            businessInput,
                                                                                                                                            partial);
                                                                                                    var
                                                                                                            actual =
                                                                                                                    ProductInputNormalizer
                                                                                                                            .normalize(
                                                                                                                                    com
                                                                                                                                            .miroir
                                                                                                                                            .application
                                                                                                                                            .shared
                                                                                                                                            .input
                                                                                                                                            .SnapshotInputReaders
                                                                                                                                            .readProductEditCommand(
                                                                                                                                                    wire),
                                                                                                                                    partial,
                                                                                                                                    admin);
                                                                                                    assertEquals(
                                                                                                            updatedErrors(
                                                                                                                    expected
                                                                                                                            .errors(),
                                                                                                                    businessInput,
                                                                                                                    partial),
                                                                                                            actual
                                                                                                                    .errors(),
                                                                                                            "Error contract changed");
                                                                                                    assertEquals(
                                                                                                            canonical(
                                                                                                                    expected
                                                                                                                            .value()),
                                                                                                            canonical(
                                                                                                                    ProductChangesMapper
                                                                                                                            .document(
                                                                                                                                    actual
                                                                                                                                            .changes())),
                                                                                                            "Normalized document changed");
                                                                                                }))));
    }
}
