package com.miroir.controller.commerce.mapper;

import com.miroir.application.commerce.command.CheckoutCommand;
import com.miroir.controller.commerce.dto.CheckoutBuyNowItemRequest;
import com.miroir.controller.commerce.dto.CheckoutRecipientRequest;
import com.miroir.controller.commerce.dto.CheckoutRequest;
import com.miroir.controller.commerce.dto.CheckoutShippingRequest;
import com.miroir.domain.shared.Values;

/** Maps HTTP data to application inputs; contains no business validation. */
public final class CheckoutRequestMapper {
    private CheckoutRequestMapper() {}

    public static CheckoutCommand toCommand(CheckoutRequest request, String userId) {
        var payments = new java.util.LinkedHashMap<String, String>();
        if (request.paymentMethods() != null)
            request.paymentMethods()
                    .forEach((shop, method) -> payments.put(shop, Values.str(method)));
        var shipping = new java.util.LinkedHashMap<String, CheckoutCommand.ShippingSelection>();
        if (request.shippingMethods() != null)
            request.shippingMethods()
                    .forEach((shop, value) -> shipping.put(shop, toCommand(value)));
        return new CheckoutCommand(
                userId,
                Values.str(request.idempotencyKey()),
                request.addressId(),
                request.addressId() != null,
                Values.str(request.addressVersion()),
                Values.str(request.carrierLegacyWardCode()),
                Values.str(request.note()),
                Boolean.TRUE.equals(request.saveAddress()),
                Boolean.TRUE.equals(request.setAsDefault()),
                request.recipient() == null ? null : toCommand(request.recipient()),
                request.buyNowItems() == null
                        ? null
                        : request.buyNowItems().stream()
                                .map(CheckoutRequestMapper::toCommand)
                                .toList(),
                payments,
                shipping);
    }

    public static CheckoutCommand.Recipient toCommand(CheckoutRecipientRequest request) {
        return new CheckoutCommand.Recipient(
                Values.str(
                        request.recipientName() != null ? request.recipientName() : request.name()),
                Values.str(request.phone()),
                Values.str(request.label()),
                Values.str(request.addressLine()),
                Values.str(request.provinceCode()),
                Values.str(request.districtCode()),
                Values.str(request.wardCode()),
                Values.str(request.addressVersion()),
                Values.str(request.carrierLegacyWardCode()),
                Values.str(request.note()),
                Boolean.TRUE.equals(request.isDefault()),
                request.isDefault() != null);
    }

    public static CheckoutCommand.BuyNowItem toCommand(CheckoutBuyNowItemRequest request) {
        double value = request == null || request.quantity() == null ? 0 : request.quantity();
        boolean valid =
                Double.isFinite(value)
                        && value >= 1
                        && value == Math.rint(value)
                        && value <= Long.MAX_VALUE;
        return new CheckoutCommand.BuyNowItem(
                request == null ? "" : Values.str(request.productId()),
                request == null ? "" : Values.str(request.variantId()),
                new CheckoutCommand.Quantity((long) value, valid));
    }

    public static CheckoutCommand.ShippingSelection toCommand(CheckoutShippingRequest request) {
        return request == null
                ? new CheckoutCommand.ShippingSelection(null, null, 0)
                : new CheckoutCommand.ShippingSelection(
                        request.provider(),
                        request.serviceId(),
                        request.fee() == null ? 0 : request.fee());
    }
}
