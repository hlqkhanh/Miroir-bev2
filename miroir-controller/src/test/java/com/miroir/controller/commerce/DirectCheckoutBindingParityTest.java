package com.miroir.controller.commerce;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.controller.commerce.dto.CheckoutRequest;
import com.miroir.controller.commerce.mapper.CheckoutRequestMapper;
import com.miroir.controller.oracle.LegacyCheckoutRequest;

import org.junit.jupiter.api.*;

import tools.jackson.databind.json.JsonMapper;

import java.util.*;
import java.util.stream.*;

class DirectCheckoutBindingParityTest {
    private final JsonMapper json = JsonMapper.builder().build();

    @TestFactory
    Stream<DynamicTest> supportedCheckoutFieldsMatchBaselineWithUnifiedNullSemantics() {
        var cases = new ArrayList<String>();
        cases.add("{}");
        for (String field :
                List.of(
                        "idempotencyKey",
                        "addressId",
                        "addressVersion",
                        "carrierLegacyWardCode",
                        "note"))
            for (String value : List.of("null", "\"\"", "\"sample\"", "1"))
                cases.add("{\"" + field + "\":" + value + "}");
        for (String field : List.of("saveAddress", "setAsDefault"))
            for (String value : List.of("null", "true", "false"))
                cases.add("{\"" + field + "\":" + value + "}");
        for (String value :
                List.of(
                        "null",
                        "{}",
                        "{\"name\":\"An\",\"provinceCode\":1}",
                        "{\"recipientName\":null,\"name\":\"alias\",\"isDefault\":null}"))
            cases.add("{\"recipient\":" + value + "}");
        for (String value :
                List.of(
                        "null",
                        "[]",
                        "[{}]",
                        "[{\"productId\":\"p\",\"variantId\":\"v\",\"quantity\":1}]"))
            cases.add("{\"buyNowItems\":" + value + "}");
        for (String value : List.of("null", "{}", "{\"shop\":\"cash\"}", "{\"shop\":null}"))
            cases.add("{\"paymentMethods\":" + value + "}");
        for (String value :
                List.of(
                        "null",
                        "{}",
                        "{\"shop\":null}",
                        "{\"shop\":{\"provider\":\"GHN\",\"service_id\":12,\"fee\":\"10000\"}}"))
            cases.add("{\"shippingMethods\":" + value + "}");
        return cases.stream().map(body -> DynamicTest.dynamicTest(body, () -> compare(body)));
    }

    @SuppressWarnings("unchecked")
    private void compare(String body) {
        Map<String, Object> reference = json.readValue(body, Map.class);
        for (String key : List.of("addressId", "buyNowItems"))
            if (reference.get(key) == null) reference.remove(key);
        if (reference.get("recipient") instanceof Map<?, ?> raw) {
            var recipient = (Map<String, Object>) raw;
            for (String key : List.of("recipientName", "isDefault"))
                if (recipient.get(key) == null) recipient.remove(key);
        }
        var expected = LegacyCheckoutRequest.fromJson(reference).toCommand("u");
        var actual =
                CheckoutRequestMapper.toCommand(json.readValue(body, CheckoutRequest.class), "u");
        assertEquals(expected, actual);
    }
}
