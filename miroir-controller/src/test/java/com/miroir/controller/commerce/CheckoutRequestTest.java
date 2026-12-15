package com.miroir.controller.commerce;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.commerce.command.CheckoutCommand;
import com.miroir.application.shared.ApiFailure;
import com.miroir.controller.commerce.dto.CheckoutRequest;
import com.miroir.controller.commerce.mapper.CheckoutRequestMapper;

import org.junit.jupiter.api.Test;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.util.*;

class CheckoutRequestTest {
    private final JsonMapper json = JsonMapper.builder().build();

    private CheckoutCommand command(String body) {
        return CheckoutRequestMapper.toCommand(
                json.readValue(body, CheckoutRequest.class), "authenticated-user");
    }

    @Test
    void authenticatedIdentityAndPaymentDefaultsArePreserved() {
        var input =
                command(
                        "{\"userId\":\"attacker\",\"idempotencyKey\":\" key"
                                + " \",\"paymentMethods\":{\"s\":\"bank_transfer\"}}");
        assertEquals("authenticated-user", input.userId());
        assertEquals(" key ", input.idempotencyKey());
        assertEquals("bank_transfer", input.paymentFor("s"));
        assertEquals("cash", input.paymentFor("other"));
        assertNull(input.buyNowLines());
        assertThrows(
                UnsupportedOperationException.class, () -> input.paymentMethods().put("x", "cash"));
    }

    @Test
    void missingAndNullUseCartAddressWhileBlankRemainsExplicit() {
        assertEquals("saved", command("{}").selectedAddressId("saved"));
        assertEquals("saved", command("{\"addressId\":null}").selectedAddressId("saved"));
        assertEquals("", command("{\"addressId\":\"\"}").selectedAddressId("saved"));
    }

    @Test
    void nullBuyNowUsesCartButEmptyListIsRejected() {
        assertNull(command("{\"buyNowItems\":null}").buyNowLines());
        assertEquals(
                "buyNowItems must contain at least one item.",
                assertThrows(ApiFailure.class, () -> command("{\"buyNowItems\":[]}").buyNowLines())
                        .getMessage());
        assertThrows(JacksonException.class, () -> command("{\"buyNowItems\":{}}"));
    }

    @Test
    void typedQuantitiesAcceptIntegralNumbersAndRejectFractionalOrMissing() {
        for (String value : List.of("1", "1.0", "\"1\"", "\"1.0\""))
            assertEquals(
                    1,
                    command(
                                    "{\"buyNowItems\":[{\"productId\":\" p \",\"variantId\":\" v"
                                            + " \",\"quantity\":"
                                            + value
                                            + "}]}")
                            .buyNowLines()
                            .getFirst()
                            .quantity());
        for (String value : List.of("null", "0", "-1", "1.5"))
            assertEquals(
                    "quantity must be a positive integer.",
                    assertThrows(
                                    ApiFailure.class,
                                    () ->
                                            command(
                                                            "{\"buyNowItems\":[{\"productId\":\"p\",\"variantId\":\"v\",\"quantity\":"
                                                                    + value
                                                                    + "}]}")
                                                    .buyNowLines())
                            .getMessage());
        assertThrows(
                JacksonException.class,
                () -> command("{\"buyNowItems\":[{\"quantity\":\"bad\"}]}"));
    }

    @Test
    void duplicateAndMissingVariantErrorsRemainBusinessValidation() {
        assertEquals(
                "Each buy-now item requires productId and variantId.",
                assertThrows(
                                ApiFailure.class,
                                () -> command("{\"buyNowItems\":[{\"quantity\":1}]}").buyNowLines())
                        .getMessage());
        assertEquals(
                "Duplicate product variant in buyNowItems.",
                assertThrows(
                                ApiFailure.class,
                                () ->
                                        command(
                                                        "{\"buyNowItems\":[{\"productId\":\"p\",\"variantId\":\"v\",\"quantity\":1},{\"productId\":\""
                                                            + " p \",\"variantId\":\"v\",\"quantity\":1}]}")
                                                .buyNowLines())
                        .getMessage());
    }

    @Test
    void recipientAliasesAndNullableDefaultFlagMapToNamedFields() {
        var input =
                command(
                        "{\"addressId\":\"saved\",\"setAsDefault\":true,\"recipient\":{\"recipientName\":null,\"name\":\"An\",\"provinceCode\":1}}");
        assertNull(input.selectedAddressId("saved"));
        assertEquals("An", input.recipient().recipientName());
        assertEquals("1", input.recipient().provinceCode());
        var address = input.recipient().addressCommand(input.setAsDefault());
        assertNull(address.isDefault());
        assertTrue(address.setAsDefault());
        assertFalse(
                command("{\"recipient\":{\"isDefault\":false}}")
                        .recipient()
                        .addressCommand(true)
                        .isDefault());
    }

    @Test
    void providerServiceIdentifiersKeepTheirJsonType() {
        var input =
                command(
                        "{\"paymentMethods\":{\"s\":null},\"shippingMethods\":{\"number\":{\"service_id\":12,\"fee\":\"10000\"},\"text\":{\"service_id\":\"12\"}}}");
        assertEquals("", input.paymentFor("s"));
        assertInstanceOf(Number.class, input.shippingFor("number").serviceId());
        assertEquals("12", input.shippingFor("text").serviceId());
        assertEquals(10000, input.shippingFor("number").fee());
    }
}
