package com.miroir.controller.oracle;

import static com.miroir.domain.shared.Values.*;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.miroir.application.commerce.command.CheckoutCommand;
import com.miroir.application.commerce.command.CheckoutCommand.*;

import java.util.*;

/** HTTP compatibility adapter: normalize legacy JSON once, then expose named, typed fields. */
public record LegacyCheckoutRequest(
        String idempotencyKey,
        String addressId,
        boolean addressIdProvided,
        String addressVersion,
        String carrierLegacyWardCode,
        String note,
        boolean saveAddress,
        boolean setAsDefault,
        Recipient recipient,
        List<BuyNowItem> buyNowItems,
        Map<String, String> paymentMethods,
        Map<String, ShippingSelection> shippingMethods) {

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static LegacyCheckoutRequest fromJson(Map<String, Object> json) {
        var payments = new LinkedHashMap<String, String>();
        obj(json.get("paymentMethods")).forEach((shop, method) -> payments.put(shop, str(method)));
        var shipping = new LinkedHashMap<String, ShippingSelection>();
        obj(json.get("shippingMethods"))
                .forEach(
                        (shop, value) -> {
                            var selected = obj(value);
                            // Missing/null provider must remain null, rather than an empty string.
                            shipping.put(
                                    shop,
                                    new ShippingSelection(
                                            selected.get("provider") == null
                                                    ? null
                                                    : str(selected.get("provider")),
                                            selected.get("service_id"),
                                            number(selected.get("fee"))));
                        });
        List<BuyNowItem> items =
                json.containsKey("buyNowItems")
                        ? docs(json.get("buyNowItems")).stream()
                                .map(
                                        item ->
                                                new BuyNowItem(
                                                        text(item, "productId"),
                                                        text(item, "variantId"),
                                                        quantity(item.get("quantity"))))
                                .toList()
                        : null;
        Recipient recipient = null;
        if (json.get("recipient") != null) {
            var input = obj(json.get("recipient"));
            recipient =
                    new Recipient(
                            str(input.getOrDefault("recipientName", input.get("name"))),
                            text(input, "phone"),
                            text(input, "label"),
                            text(input, "addressLine"),
                            text(input, "provinceCode"),
                            text(input, "districtCode"),
                            text(input, "wardCode"),
                            text(input, "addressVersion"),
                            text(input, "carrierLegacyWardCode"),
                            text(input, "note"),
                            yes(input.get("isDefault")),
                            input.containsKey("isDefault"));
        }
        return new LegacyCheckoutRequest(
                text(json, "idempotencyKey"),
                json.get("addressId") == null ? null : str(json.get("addressId")),
                json.containsKey("addressId"),
                text(json, "addressVersion"),
                text(json, "carrierLegacyWardCode"),
                text(json, "note"),
                yes(json.get("saveAddress")),
                yes(json.get("setAsDefault")),
                recipient,
                items,
                payments,
                shipping);
    }

    private static Quantity quantity(Object raw) {
        long value = number(raw);
        // Keep the old number(raw) + Double.parseDouble check, including string-vs-number behavior.
        boolean valid = value >= 1 && Double.parseDouble(str(raw)) == value;
        return new Quantity(value, valid);
    }

    public CheckoutCommand toCommand(String authenticatedUserId) {
        return new CheckoutCommand(
                authenticatedUserId,
                idempotencyKey,
                addressId,
                addressIdProvided,
                addressVersion,
                carrierLegacyWardCode,
                note,
                saveAddress,
                setAsDefault,
                recipient,
                buyNowItems,
                paymentMethods,
                shippingMethods);
    }
}
