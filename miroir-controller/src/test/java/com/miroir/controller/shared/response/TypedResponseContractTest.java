package com.miroir.controller.shared.response;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.controller.catalog.response.ProductResponse;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.*;

class TypedResponseContractTest {
    private static final JsonMapper JSON =
            JsonMapper.builder().filterProvider(ResponseFieldFilter.provider()).build();
    private final ResponseMapper responses = new ResponseMapper();

    @TestFactory
    @SuppressWarnings({"rawtypes", "unchecked"})
    List<DynamicTest> standardizedEnvelopeKeepsLegacyPayloadValuesAndNulls() {
        var stream = getClass().getResourceAsStream("/response-contracts.json");
        assertNotNull(stream);
        var cases = JSON.readTree(stream);
        var tests = new ArrayList<DynamicTest>();
        for (var sample : cases)
            tests.add(
                    DynamicTest.dynamicTest(
                            sample.path("name").asString(),
                            () -> {
                                var type = Class.forName(sample.path("payloadType").asString());
                                Map<String, Object> source =
                                        JSON.convertValue(sample.path("body"), Map.class);
                                int status = sample.path("status").asInt();
                                String key =
                                        sample.path("singleKey").isNull()
                                                ? null
                                                : sample.path("singleKey").asString();
                                ResultMessage<?> actual =
                                        key == null
                                                ? responses.result(source, type, status)
                                                : sample.path("list").asBoolean()
                                                        ? responses.listFieldResult(
                                                                source, key, type, status)
                                                        : responses.fieldResult(
                                                                source, key, type, status);
                                var old = sample.path("body");
                                var expected = JSON.createObjectNode();
                                expected.put("success", old.path("success").asBoolean(true));
                                expected.put(
                                        "message",
                                        old.has("message") && old.path("message").isString()
                                                ? old.path("message").asString()
                                                : "success");
                                expected.put("code", status);
                                if (sample.path("empty").asBoolean()) expected.putNull("result");
                                else if (key != null) expected.set("result", old.get(key));
                                else {
                                    ObjectNode payload = (ObjectNode) old.deepCopy();
                                    payload.remove("success");
                                    if (payload.has("message")
                                            && (payload.path("message").isString()
                                                    || payload.path("message").isNull()))
                                        payload.remove("message");
                                    if (payload.isEmpty()) expected.putNull("result");
                                    else expected.set("result", payload);
                                }
                                equalJson(expected, JSON.valueToTree(actual), "$");
                            }));
        return tests;
    }

    private void equalJson(JsonNode expected, JsonNode actual, String path) {
        if (expected.isNumber() && actual.isNumber()) {
            assertEquals(0, expected.decimalValue().compareTo(actual.decimalValue()), path);
        } else if (expected.isObject() && actual.isObject()) {
            assertEquals(expected.size(), actual.size(), path + " keys: " + actual);
            for (var name : expected.propertyNames()) {
                assertTrue(actual.has(name), path + "." + name);
                equalJson(expected.get(name), actual.get(name), path + "." + name);
            }
        } else if (expected.isArray() && actual.isArray()) {
            assertEquals(expected.size(), actual.size(), path);
            for (int i = 0; i < expected.size(); i++)
                equalJson(expected.get(i), actual.get(i), path + "[" + i + "]");
        } else assertEquals(expected, actual, path);
    }

    @Test
    void populatedStylistOutfitsKeepTheirWarningsAndTips() throws Exception {
        try (var resource = getClass().getResourceAsStream("/stylist-populated-response.json")) {
            var source = JSON.readValue(resource, LinkedHashMap.class);
            var actual = responses.result(
                source,
                com.miroir.controller.styling.response.RecommendationResponse.class,
                200
            );
            var expected = JSON.valueToTree(source);
            ((ObjectNode) expected).remove("success");
            equalJson(expected, JSON.valueToTree(actual.result()), "$.result");
        }
    }

    @Test
    void populatedPublicOutfitsRetainStyleTagsAndHydratedProducts() {
        var source = JSON.readValue("""
            {
              "outfits": [{
                "id": "outfit", "title": "Catalog outfit", "gender": "unisex",
                "styleTags": ["casual"],
                "products": [{"id": "product", "name": "Shirt", "variants": []}]
              }],
              "pagination": {"page": 1, "limit": 12, "total": 1, "totalPages": 1}
            }
            """, LinkedHashMap.class);

        var result = responses.read(
            source,
            com.miroir.controller.styling.response.OutfitsResponse.class
        );

        equalJson(JSON.valueToTree(source), JSON.valueToTree(result), "$.outfits");
    }

    @Test
    void selectedCartVariantRetainsReferenceMeasurementsAndAllSupportedDimensions() {
        var source = JSON.readValue("""
            {
              "id": "cart",
              "groups": [{"items": [{
                "productId": "product", "variantId": "M", "quantity": 1,
                "variant": {
                  "id": "M", "fitMeasurements": {"chest": 96, "sleeveLength": 0, "outseam": 100},
                  "estimatedFitMeasurements": {
                    "source": "project_reference_template_v1", "verified": false,
                    "measurements": {"chest": 98, "sleeveLength": 0},
                    "generatedAt": "1970-01-01T00:00:00.000Z"
                  }
                }
              }]}]
            }
            """, LinkedHashMap.class);

        var result = responses.read(
            source,
            com.miroir.controller.commerce.response.CartResponse.class
        );

        equalJson(JSON.valueToTree(source), JSON.valueToTree(result), "$.cart");
    }

    @Test
    void productDetailRetainsExistingCatalogEnrichmentMetadata() {
        var source = JSON.readValue("""
            {
              "id": "enriched-product",
              "variantsMigratedAt": "1970-01-01T00:00:00.000Z",
              "stylingRole": "top",
              "stylistEnrichment": {
                "version": "reference-v1", "enrichedAt": "1970-01-01T00:00:00.000Z",
                "applicable": true, "imageReviewed": false,
                "needsMerchantConfirmation": ["material"], "notes": [],
                "sources": {"material": "reference", "stylingRole": "category"},
                "visualNotes": ""
              },
              "inventoryEnrichment": {
                "version": "inventory-reference-v1", "updatedAt": "1970-01-01T00:00:00.000Z",
                "stockPolicy": "Keep stock", "measurementPolicy": "Reference only"
              },
              "dataAdjustment": {"source": "catalog", "adjustedAt": "1970-01-01T00:00:00.000Z"}
            }
            """, LinkedHashMap.class);

        var result = responses.read(source, ProductResponse.class);

        equalJson(JSON.valueToTree(source), JSON.valueToTree(result), "$.product");
    }

    @Test
    void referenceMeasurementsRetainMetadataSizeOptionsAndSeparateGarmentPieces() {
        var source = JSON.readValue("""
            {
              "id": "reference-product",
              "variants": [
                {
                  "id": "single-size",
                  "fitMeasurements": {"chest": 96},
                  "estimatedFitMeasurements": {
                    "source": "project_reference_template_v1", "unit": "cm",
                    "verified": false, "confidence": "low", "declaredSizeLabel": "M",
                    "sizingRole": "top", "convention": "garment circumference",
                    "note": "Reference estimate only", "declaredSize": "M",
                    "referenceSize": "M", "basis": "declared_alpha_size",
                    "measurements": {"chest": 96, "sleeveLength": 0},
                    "generatedAt": "1970-01-01T00:00:00.000Z",
                    "existingMeasurementFields": ["chest"],
                    "existingMeasurementsTakePrecedence": true
                  }
                },
                {
                  "id": "multi-size-set",
                  "estimatedFitMeasurements": {
                    "verified": false,
                    "options": [
                      {"declaredSize": "M", "referenceSize": "M", "basis": "declared_alpha_size",
                       "measurements": {"top": {"chest": 96}, "bottom": {"waist": 72, "inseam": 73}}},
                      {"declaredSize": "L", "referenceSize": "L", "basis": "declared_alpha_size",
                       "measurements": {"top": {"chest": 100}, "bottom": {"waist": 76}}}
                    ]
                  }
                },
                {"id": "explicit-null", "estimatedFitMeasurements": null},
                {"id": "absent-estimate"}
              ]
            }
            """, LinkedHashMap.class);

        var result = responses.read(source, ProductResponse.class);

        equalJson(JSON.valueToTree(source), JSON.valueToTree(result), "$.product");
    }

    @Test
    void datesUseUtcMillisecondsAndAbsentFieldsStayAbsent() {
        var source = new LinkedHashMap<String, Object>();
        source.put("id", "p");
        source.put("createdAt", new Date(0));
        source.put("imageUrl", null);
        var dto = responses.read(source, ProductResponse.class);
        var result = JSON.valueToTree(dto);
        assertEquals("1970-01-01T00:00:00.000Z", result.path("createdAt").asString());
        assertTrue(result.has("imageUrl"));
        assertTrue(result.path("imageUrl").isNull());
        assertFalse(result.has("price"));
    }

    @Test
    void resultFactoriesDoNotShareMutableResponseState() {
        var first = ResultUtil.data("first");
        var second = ResultUtil.error(409, "Rejected");
        assertTrue(first.success());
        assertEquals(200, first.code());
        assertEquals("first", first.result());
        assertFalse(second.success());
        assertEquals(409, second.code());
        assertNull(second.result());
    }
}
