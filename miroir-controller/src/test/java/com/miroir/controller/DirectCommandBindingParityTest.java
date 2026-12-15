package com.miroir.controller;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.shared.input.SnapshotInputReaders;

import org.junit.jupiter.api.*;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.*;
import java.util.*;
import java.util.stream.*;

/** Tests direct command binding against existing snapshot semantics, including nested inputs. */
class DirectCommandBindingParityTest {
    private final JsonMapper json =
            JsonMapper.builder()
                    .disable(
                            tools.jackson.databind.DeserializationFeature
                                    .FAIL_ON_UNKNOWN_PROPERTIES)
                    .build();

    private record Spec(String command, List<String> fields, List<String> kinds) {}

    private static final List<Spec> SPECS =
            List.of(
                    new Spec(
                            "com.miroir.application.billing.command.PaymentCreationCommand",
                            List.of("planCode", "invoiceId"),
                            List.of("text", "text")),
                    new Spec(
                            "com.miroir.application.billing.command.PlanEditCommand",
                            List.of("amount", "trialEnabled", "name", "features"),
                            List.of("number", "boolean", "text", "strings")),
                    new Spec(
                            "com.miroir.application.catalog.command.AiUpdateCommand",
                            List.of("productIds"),
                            List.of("strings")),
                    new Spec(
                            "com.miroir.application.catalog.command.ProductEditCommand",
                            List.of(
                                    "id",
                                    "shopId",
                                    "name",
                                    "category",
                                    "description",
                                    "gender",
                                    "availability",
                                    "fitType",
                                    "fitCategory",
                                    "fitIntent",
                                    "imageUrl",
                                    "imagePublicId",
                                    "colors",
                                    "sizes",
                                    "styleTags",
                                    "occasionTags",
                                    "price",
                                    "status",
                                    "variants"),
                            List.of(
                                    "text", "text", "text", "text", "text", "text", "text", "text",
                                    "text", "text", "text", "text", "strings", "strings", "strings",
                                    "strings", "number", "text", "objects")),
                    new Spec(
                            "com.miroir.application.catalog.command.ProductReviewCommand",
                            List.of("rating", "comment", "fitFeedback", "context"),
                            List.of("number", "text", "text", "text")),
                    new Spec(
                            "com.miroir.application.catalog.command.VariantInput",
                            List.of(
                                    "id",
                                    "sku",
                                    "color",
                                    "size",
                                    "stockQuantity",
                                    "active",
                                    "costPrice",
                                    "fitMeasurements"),
                            List.of(
                                    "text", "text", "text", "text", "number", "boolean", "number",
                                    "object")),
                    new Spec(
                            "com.miroir.application.catalog.query.CatalogFilterQuery",
                            List.of(
                                    "shopId",
                                    "category",
                                    "gender",
                                    "minPrice",
                                    "maxPrice",
                                    "search",
                                    "page",
                                    "limit",
                                    "status"),
                            List.of(
                                    "text", "text", "text", "text", "text", "text", "text", "text",
                                    "text")),
                    new Spec(
                            "com.miroir.application.commerce.command.BuyNowLineInput",
                            List.of("productId", "variantId", "quantity"),
                            List.of("text", "text", "number")),
                    new Spec(
                            "com.miroir.application.commerce.command.BuyNowPreviewCommand",
                            List.of("items"),
                            List.of("objects")),
                    new Spec(
                            "com.miroir.application.commerce.command.CartAddressCommand",
                            List.of("addressId"),
                            List.of("text")),
                    new Spec(
                            "com.miroir.application.commerce.command.CartItemCommand",
                            List.of("productId", "variantId", "quantity"),
                            List.of("text", "text", "number")),
                    new Spec(
                            "com.miroir.application.commerce.command.OrderActionCommand",
                            List.of(
                                    "status",
                                    "action",
                                    "reason",
                                    "approved",
                                    "instructions",
                                    "message"),
                            List.of("text", "text", "text", "boolean", "text", "text")),
                    new Spec(
                            "com.miroir.application.commerce.command.ShippingRatesCommand",
                            List.of("shopId", "deliveryAddress", "itemsValue", "itemsWeight"),
                            List.of("text", "object", "number", "number")),
                    new Spec(
                            "com.miroir.application.commerce.query.OrderFilterQuery",
                            List.of("status", "paymentStatus"),
                            List.of("text", "text")),
                    new Spec(
                            "com.miroir.application.conversation.command.OpenConversationCommand",
                            List.of("shopId", "userId", "orderId", "contextType", "contextId"),
                            List.of("text", "text", "text", "text", "text")),
                    new Spec(
                            "com.miroir.application.conversation.command.SendMessageCommand",
                            List.of("text", "clientMessageId", "contextType", "contextId"),
                            List.of("text", "text", "text", "text")),
                    new Spec(
                            "com.miroir.application.conversation.query.ConversationPageQuery",
                            List.of("limit", "cursor", "before"),
                            List.of("text", "text", "text")),
                    new Spec(
                            "com.miroir.application.identity.command.BankTransferInput",
                            List.of(
                                    "bankTransferEnabled",
                                    "bankName",
                                    "accountHolder",
                                    "accountNumber",
                                    "qrImageUrl",
                                    "qrImagePublicId"),
                            List.of("boolean", "text", "text", "text", "text", "text")),
                    new Spec(
                            "com.miroir.application.identity.command.ContactInput",
                            List.of(
                                    "email",
                                    "phone",
                                    "address",
                                    "website",
                                    "facebook",
                                    "instagram"),
                            List.of("text", "text", "text", "text", "text", "text")),
                    new Spec(
                            "com.miroir.application.identity.command.LoginCommand",
                            List.of("email", "password"),
                            List.of("text", "text")),
                    new Spec(
                            "com.miroir.application.identity.command.OwnerDeletionCommand",
                            List.of("email", "password", "confirmation"),
                            List.of("text", "text", "text")),
                    new Spec(
                            "com.miroir.application.identity.command.PasswordResetCommand",
                            List.of("email", "accountType", "otp", "newPassword"),
                            List.of("text", "text", "text", "text")),
                    new Spec(
                            "com.miroir.application.identity.command.ProfileCommand",
                            List.of(
                                    "gender",
                                    "bodyShape",
                                    "skinTone",
                                    "modelImageUrl",
                                    "modelImagePublicId",
                                    "fitPreference",
                                    "stylePreferences",
                                    "height",
                                    "weight",
                                    "bust",
                                    "waist",
                                    "hips",
                                    "shoulder",
                                    "measurements",
                                    "fitConsent"),
                            List.of(
                                    "text", "text", "text", "text", "text", "text", "strings",
                                    "number", "number", "number", "number", "number", "number",
                                    "object", "boolean")),
                    new Spec(
                            "com.miroir.application.identity.command.RegistrationCommand",
                            List.of("email", "name", "password"),
                            List.of("text", "text", "text")),
                    new Spec(
                            "com.miroir.application.identity.command.ShopEditCommand",
                            List.of(
                                    "name",
                                    "slug",
                                    "status",
                                    "ownerId",
                                    "description",
                                    "logoUrl",
                                    "coverUrl",
                                    "contact",
                                    "paymentSettings"),
                            List.of(
                                    "text", "text", "text", "text", "text", "text", "text",
                                    "object", "object")),
                    new Spec(
                            "com.miroir.application.reporting.command.ActivitySimulationCommand",
                            List.of("targetMau", "targetViews"),
                            List.of("number", "number")),
                    new Spec(
                            "com.miroir.application.reporting.command.CustomerDeletionCommand",
                            List.of("ids", "id", "emails", "email"),
                            List.of("strings", "text", "strings", "text")),
                    new Spec(
                            "com.miroir.application.reporting.command.ShopEventCommand",
                            List.of(
                                    "shopId",
                                    "productId",
                                    "userId",
                                    "eventType",
                                    "sessionId",
                                    "metadata"),
                            List.of("text", "text", "text", "text", "text", "map")),
                    new Spec(
                            "com.miroir.application.reporting.query.ActivityTargetsQuery",
                            List.of("targetMau", "targetViews"),
                            List.of("text", "text")),
                    new Spec(
                            "com.miroir.application.reporting.query.AdminFilterQuery",
                            List.of("status", "search", "category", "shopId"),
                            List.of("text", "text", "text", "text")),
                    new Spec(
                            "com.miroir.application.reporting.query.CustomerReportQuery",
                            List.of("range", "month", "page", "search", "status"),
                            List.of("text", "text", "text", "text", "text")),
                    new Spec(
                            "com.miroir.application.reporting.query.RevenuePeriodQuery",
                            List.of("from", "to"),
                            List.of("text", "text")),
                    new Spec(
                            "com.miroir.application.returns.command.DisputeEditCommand",
                            List.of("message", "status", "resolution"),
                            List.of("text", "text", "text")),
                    new Spec(
                            "com.miroir.application.returns.command.ReturnActionCommand",
                            List.of("message", "approved", "reason", "instructions"),
                            List.of("text", "boolean", "text", "text")),
                    new Spec(
                            "com.miroir.application.returns.command.ReturnFormCommand",
                            List.of(
                                    "items",
                                    "reason",
                                    "reasonCode",
                                    "bankName",
                                    "accountNumber",
                                    "accountHolder",
                                    "trackingCode",
                                    "note"),
                            List.of(
                                    "text", "text", "text", "text", "text", "text", "text",
                                    "text")),
                    new Spec(
                            "com.miroir.application.returns.command.ReturnLineInput",
                            List.of("productId", "variantId", "quantity"),
                            List.of("text", "text", "number")),
                    new Spec(
                            "com.miroir.application.returns.query.CaseFilterQuery",
                            List.of("status", "search"),
                            List.of("text", "text")),
                    new Spec(
                            "com.miroir.application.shared.command.MeasurementsInput",
                            List.of(
                                    "height",
                                    "weight",
                                    "bust",
                                    "waist",
                                    "hips",
                                    "shoulder",
                                    "chest",
                                    "length",
                                    "sleeveLength",
                                    "inseam",
                                    "outseam"),
                            List.of(
                                    "number", "number", "number", "number", "number", "number",
                                    "number", "number", "number", "number", "number")),
                    new Spec(
                            "com.miroir.application.shipping.command.AddressEditCommand",
                            List.of(
                                    "recipientName",
                                    "name",
                                    "phone",
                                    "label",
                                    "addressLine",
                                    "provinceCode",
                                    "provinceName",
                                    "districtCode",
                                    "districtName",
                                    "wardCode",
                                    "wardName",
                                    "addressVersion",
                                    "carrierLegacyWardCode",
                                    "note",
                                    "isDefault",
                                    "setAsDefault",
                                    "province",
                                    "district",
                                    "ward",
                                    "address_detail"),
                            List.of(
                                    "text", "text", "text", "text", "text", "text", "text", "text",
                                    "text", "text", "text", "text", "text", "text", "boolean",
                                    "boolean", "text", "text", "text", "text")),
                    new Spec(
                            "com.miroir.application.shipping.command.CredentialsInput",
                            List.of("client_id", "api_token"),
                            List.of("text", "text")),
                    new Spec(
                            "com.miroir.application.shipping.command.PickupAddressInput",
                            List.of(
                                    "addressVersion",
                                    "provinceCode",
                                    "districtCode",
                                    "wardCode",
                                    "province_code",
                                    "district_code",
                                    "ward_code",
                                    "province_name",
                                    "district_name",
                                    "ward_name",
                                    "address_detail",
                                    "phone",
                                    "contact_name",
                                    "carrierLegacyWardCode"),
                            List.of(
                                    "text", "text", "text", "text", "text", "text", "text", "text",
                                    "text", "text", "text", "text", "text", "text")),
                    new Spec(
                            "com.miroir.application.shipping.command.ShippingConfigurationCommand",
                            List.of(
                                    "is_active",
                                    "environment",
                                    "shop_code",
                                    "pickup_address",
                                    "credentials"),
                            List.of("boolean", "text", "text", "object", "object")),
                    new Spec(
                            "com.miroir.application.styling.command.BudgetInput",
                            List.of("min", "max", "total"),
                            List.of("number", "number", "number")),
                    new Spec(
                            "com.miroir.application.styling.command.FashionFeedbackCommand",
                            List.of("eventType", "userId", "productIds", "reason", "outfitId"),
                            List.of("text", "text", "strings", "text", "text")),
                    new Spec(
                            "com.miroir.application.styling.command.FitEventCommand",
                            List.of(
                                    "productId",
                                    "shopId",
                                    "variantId",
                                    "type",
                                    "dataStatus",
                                    "confidence"),
                            List.of("text", "text", "text", "text", "text", "text")),
                    new Spec(
                            "com.miroir.application.styling.command.FitFeedbackCommand",
                            List.of("variantId", "outcome"),
                            List.of("text", "text")),
                    new Spec(
                            "com.miroir.application.styling.command.FitRecommendationCommand",
                            List.of("productId", "fitPreference", "profileOverride"),
                            List.of("text", "text", "object")),
                    new Spec(
                            "com.miroir.application.styling.command.OutfitRecommendationCommand",
                            List.of(
                                    "prompt",
                                    "gender",
                                    "desiredOutfitCount",
                                    "occasion",
                                    "bodyShape",
                                    "skinTone",
                                    "feedback",
                                    "stylePreferences",
                                    "budget",
                                    "profile",
                                    "measurements"),
                            List.of(
                                    "text", "text", "number", "text", "text", "text", "text",
                                    "strings", "object", "object", "object")),
                    new Spec(
                            "com.miroir.application.styling.command.StyleProfileInput",
                            List.of(
                                    "gender",
                                    "bodyShape",
                                    "skinTone",
                                    "occasion",
                                    "feedback",
                                    "stylePreferences",
                                    "fitPreference",
                                    "measurements",
                                    "height",
                                    "weight",
                                    "bust",
                                    "waist",
                                    "hips",
                                    "shoulder"),
                            List.of(
                                    "text", "text", "text", "text", "text", "strings", "text",
                                    "object", "number", "number", "number", "number", "number",
                                    "number")),
                    new Spec(
                            "com.miroir.application.styling.command.TryOnCommand",
                            List.of("tryOnType", "batchSize", "productId"),
                            List.of("text", "number", "text")));

    private static List<String> valid(String kind) {
        return switch (kind) {
            case "text" -> List.of("null", "\"\"", "\"sample\"", "1");
            case "number" -> List.of("null", "0", "1.5", "-1", "\"2\"");
            case "boolean" -> List.of("null", "true", "false");
            case "strings" -> List.of("null", "[]", "[\"red\",\"blue\"]");
            case "objects" -> List.of("null", "[]", "[{}]");
            default -> List.of("null", "{}", "{\"unknown\":true}");
        };
    }

    @TestFactory
    Stream<DynamicTest> typedHttpFieldsMapToTypedCommands() {
        return SPECS.stream()
                .flatMap(
                        spec ->
                                Stream.concat(
                                        Stream.of(
                                                DynamicTest.dynamicTest(
                                                        spec.command() + " missing",
                                                        () -> compare(spec, "{}"))),
                                        IntStream.range(0, spec.fields().size())
                                                .boxed()
                                                .flatMap(
                                                        index ->
                                                                valid(spec.kinds().get(index))
                                                                        .stream()
                                                                        .map(
                                                                                value ->
                                                                                        DynamicTest
                                                                                                .dynamicTest(
                                                                                                        spec
                                                                                                                        .command()
                                                                                                                + " "
                                                                                                                + spec.fields()
                                                                                                                        .get(
                                                                                                                                index)
                                                                                                                + "="
                                                                                                                + value,
                                                                                                        () ->
                                                                                                                compare(
                                                                                                                        spec,
                                                                                                                        "{\""
                                                                                                                                + spec.fields()
                                                                                                                                        .get(
                                                                                                                                                index)
                                                                                                                                + "\":"
                                                                                                                                + value
                                                                                                                                + "}"))))));
    }

    @SuppressWarnings("unchecked")
    private void compare(Spec spec, String body) throws Exception {
        var input = json.readValue(body, Map.class);
        Object expected =
                SnapshotInputReaders.class
                        .getMethod(
                                "read" + Class.forName(spec.command()).getSimpleName(), Map.class)
                        .invoke(null, input);
        Object actual = json.readValue(body, Class.forName(spec.command()));
        assertEquals(expected, actual, body);
    }

    @TestFactory
    Stream<DynamicTest> unknownFieldsRemainIgnoredForAllDirectInputs() {
        return SPECS.stream()
                .map(
                        spec ->
                                DynamicTest.dynamicTest(
                                        spec.command() + " ignores fields outside the API contract",
                                        () ->
                                                compare(
                                                        spec,
                                                        "{\"unknownFutureField\":{\"nested\":[1,true,null]}}")));
    }

    @TestFactory
    Stream<DynamicTest> incompatibleJsonShapesAreRejectedByJackson() {
        return SPECS.stream()
                .flatMap(
                        spec ->
                                IntStream.range(0, spec.fields().size())
                                        .mapToObj(
                                                index ->
                                                        DynamicTest.dynamicTest(
                                                                spec.command()
                                                                        + " rejects malformed "
                                                                        + spec.fields().get(index),
                                                                () -> {
                                                                    String kind =
                                                                            spec.kinds().get(index);
                                                                    String invalid =
                                                                            kind.equals("map")
                                                                                    ? "[]"
                                                                                    : kind.equals(
                                                                                                    "object")
                                                                                            ? "\"not-an-object\""
                                                                                            : "{}";
                                                                    assertThrows(
                                                                            JacksonException.class,
                                                                            () ->
                                                                                    json.readValue(
                                                                                            "{\""
                                                                                                    + spec.fields()
                                                                                                            .get(
                                                                                                                    index)
                                                                                                    + "\":"
                                                                                                    + invalid
                                                                                                    + "}",
                                                                                            Class
                                                                                                    .forName(
                                                                                                            spec
                                                                                                                    .command())));
                                                                })));
    }

    @Test
    void requestsAndCommandsContainOnlyTypedDataWithoutCustomBindingOrMappingMethods()
            throws Exception {
        for (var spec : SPECS) {
            var dto = Class.forName(spec.command());
            assertTrue(dto.isRecord());
            for (var field : dto.getRecordComponents()) {
                assertFalse(
                        field.getGenericType()
                                .getTypeName()
                                .matches(".*(?:HttpField|InputField).*"));
                assertFalse(field.getType().getName().startsWith("com.miroir.controller"));
                assertFalse(
                        Arrays.stream(field.getAccessor().getAnnotations())
                                .anyMatch(
                                        a ->
                                                a.annotationType()
                                                        .getSimpleName()
                                                        .equals("JsonDeserialize")));
            }
            assertThrows(NoSuchMethodException.class, () -> dto.getMethod("toCommand"));
            assertThrows(NoSuchMethodException.class, () -> dto.getMethod("toQuery"));
            for (var field : Class.forName(spec.command()).getRecordComponents())
                assertFalse(
                        field.getGenericType()
                                .getTypeName()
                                .matches(".*(?:HttpField|InputField).*"));
        }
    }
}
