package com.miroir.controller;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.billing.command.*;
import com.miroir.application.catalog.ProductInputNormalizer;
import com.miroir.application.catalog.command.*;
import com.miroir.application.catalog.query.*;
import com.miroir.application.conversation.command.*;
import com.miroir.application.conversation.query.*;
import com.miroir.application.identity.command.*;
import com.miroir.application.identity.model.ProfileChanges;
import com.miroir.application.shipping.command.*;
import com.miroir.application.styling.command.*;
import com.miroir.controller.billing.dto.PaymentWebhookRequest;
import com.miroir.controller.billing.mapper.PaymentWebhookMapper;
import com.miroir.controller.shared.input.RequestBinding;

import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.*;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.*;
import java.util.*;

class TypedInputCompatibilityTest {
    private final JsonMapper json =
            JsonMapper.builder()
                    .disable(
                            tools.jackson.databind.DeserializationFeature
                                    .FAIL_ON_UNKNOWN_PROPERTIES)
                    .build();

    @Test
    void profileNullAndMissingRetainWhileFalseIsAnExplicitRevocation() {
        var missing = json.readValue("{}", ProfileCommand.class);
        var input = json.readValue("{\"height\":null,\"fitConsent\":false}", ProfileCommand.class);

        assertNull(input.height());
        assertNull(missing.height());
        assertFalse(
                ProfileChanges.normalize(missing, java.time.Instant.EPOCH)
                        .fitConsentAt()
                        .specified());
        var changes = ProfileChanges.normalize(input, java.time.Instant.EPOCH);
        assertTrue(changes.fitConsentAt().specified());
        assertNull(changes.fitConsentAt().value());
    }

    @Test
    void productAndVariantNormalizationUseDirectTypedProperties() {
        var input =
                json.readValue(
                        "{\"price\":200000.75,\"variants\":[{\"sku\":\"S\",\"stockQuantity\":\"2\",\"active\":false,\"costPrice\":null,\"fitMeasurements\":{\"chest\":50.5}}]}",
                        ProductEditCommand.class);
        var result = ProductInputNormalizer.normalize(input, true, false);
        assertTrue(result.errors().isEmpty());
        var variant = result.changes().variants().value().getFirst();
        assertEquals(2, variant.stockQuantity());
        assertFalse(variant.active());
        assertFalse(variant.costPrice().specified());
        assertEquals(50.5, variant.measurements().chest());
        assertEquals("out_of_stock", result.changes().availability().value());
    }

    @Test
    void malformedTypesFailBindingAndInvalidTypedValuesFailBusinessValidation() {
        assertThrows(
                JacksonException.class,
                () -> json.readValue("{\"price\":\"bad\"}", ProductEditCommand.class));
        assertThrows(
                JacksonException.class,
                () -> json.readValue("{\"variants\":{}}", ProductEditCommand.class));
        var input = json.readValue("{\"price\":-1}", ProductEditCommand.class);

        assertEquals(
                List.of("price must be a non-negative number."),
                ProductInputNormalizer.normalize(input, true, false).errors());
    }

    @Test
    void addressAliasesAndExplicitFalseRemainAvailableToTheUseCase() {
        var input =
                json.readValue(
                        "{\"name\":\"An\",\"recipientName\":null,\"isDefault\":false,\"wardCode\":\"0001\"}",
                        AddressEditCommand.class);
        assertNull(input.recipientName());
        assertEquals("An", input.name());
        assertFalse(input.isDefault());
        assertEquals("0001", input.wardCode());
    }

    @Test
    void carrierCredentialsRetainMissingAndMaskedValues() {
        var input =
                json.readValue(
                        "{\"credentials\":{\"api_token\":\"******oken\"},\"pickup_address\":{}}",
                        ShippingConfigurationCommand.class);
        assertNull(input.credentials().client_id());
        assertEquals("******oken", input.credentials().api_token());
        assertNotNull(input.pickup_address());
    }

    @Test
    void webhookKeepsOpaqueSignedDataAndProviderExtensions() {
        var input =
                PaymentWebhookMapper.toCommand(
                        json.readValue(
                                "{\"code\":\"00\",\"success\":true,\"signature\":\"test\",\"desc\":null,\"data\":{\"orderCode\":1234567890123,\"items\":[null,{\"name\":\"Vé\"}]},\"providerVersion\":2,\"extensions\":{\"x\":null}}",
                                PaymentWebhookRequest.class));
        assertEquals("test", input.signature());
        assertTrue(input.success());
        assertNull(input.desc());
        assertEquals(1234567890123L, input.data().get("orderCode"));
        assertEquals(2, input.extensions().get("providerVersion"));
        assertTrue(((Map<?, ?>) input.extensions().get("extensions")).containsKey("x"));
    }

    @Test
    void openingChatFromOrderKeepsTheOrderIdentifier() {
        var input = json.readValue("{\"orderId\":\"order-123\"}", OpenConversationCommand.class);

        assertEquals("order-123", input.orderId());
        assertNull(input.shopId());
    }

    @Test
    void queryAndMultipartKeepFirstRepeatedParameterSemantics() {
        var query =
                RequestBinding.parameters(
                        Map.of("limit", new String[] {"bad", "12"}, "search", new String[] {""}),
                        CatalogFilterQuery.class);
        assertEquals("bad", query.limit());
        assertEquals("", query.search());
        assertNull(query.page());
        var form =
                RequestBinding.parameters(
                        Map.of("batchSize", new String[] {"2", "4"}), TryOnCommand.class);
        assertEquals(2d, form.batchSize());
    }

    @Test
    void controllersCannotReintroduceRawMapHttpInputs() throws Exception {
        Path root = Path.of("src/main/java");
        int controllers = 0, bodies = 0;
        try (var files = Files.walk(root)) {
            for (var path : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String name =
                        root.relativize(path)
                                .toString()
                                .replace('\\', '.')
                                .replace('/', '.')
                                .replace(".java", "");
                Class<?> type = Class.forName(name);
                if (!type.isAnnotationPresent(RestController.class)) continue;
                controllers++;
                for (var method : type.getDeclaredMethods())
                    for (var parameter : method.getParameters()) {
                        if (parameter.isAnnotationPresent(RequestBody.class)) {
                            bodies++;
                            assertFalse(
                                    Map.class.isAssignableFrom(parameter.getType()),
                                    type.getName() + "." + method.getName());
                            assertTrue(
                                    parameter.getType().isRecord()
                                            || parameter.getType() == PaymentWebhookRequest.class,
                                    "HTTP body must have named DTO fields (webhook also captures"
                                            + " signed extensions)");
                        }
                        if (parameter.isAnnotationPresent(RequestParam.class))
                            assertFalse(
                                    Map.class.isAssignableFrom(parameter.getType()),
                                    type.getName() + "." + method.getName());
                    }
            }
        }
        assertTrue(controllers >= 30);
        assertTrue(bodies >= 50);
    }
}
