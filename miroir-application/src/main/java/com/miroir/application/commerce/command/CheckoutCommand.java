package com.miroir.application.commerce.command;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shipping.command.AddressEditCommand;
import com.miroir.domain.commerce.model.CartLine;

import java.util.*;

/** Authenticated checkout input. No HTTP or JSON dependency. */
public record CheckoutCommand(
        String userId,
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

    public CheckoutCommand {
        buyNowItems = buyNowItems == null ? null : List.copyOf(buyNowItems);
        paymentMethods = Collections.unmodifiableMap(new LinkedHashMap<>(paymentMethods));
        shippingMethods = Collections.unmodifiableMap(new LinkedHashMap<>(shippingMethods));
    }

    /** Null means use the saved cart; an empty list means an invalid buy-now request. */
    public List<CartLine> buyNowLines() {
        if (buyNowItems == null) return null;
        require(!buyNowItems.isEmpty(), 400, "buyNowItems must contain at least one item.");
        Set<String> seen = new HashSet<>();
        List<CartLine> lines = new ArrayList<>();
        for (var item : buyNowItems) {
            require(item.quantity().valid(), 400, "quantity must be a positive integer.");
            String product = item.productId().trim(), variant = item.variantId().trim();
            require(
                    !product.isBlank() && !variant.isBlank(),
                    400,
                    "Each buy-now item requires productId and variantId.");
            require(
                    seen.add(product + ":" + variant),
                    400,
                    "Duplicate product variant in buyNowItems.");
            lines.add(new CartLine(product, variant, item.quantity().value()));
        }
        return lines;
    }

    public String paymentFor(String shopId) {
        return paymentMethods.getOrDefault(shopId, "cash");
    }

    public String selectedAddressId(String cartAddressId) {
        return recipient != null ? null : addressIdProvided ? addressId : cartAddressId;
    }

    public ShippingSelection shippingFor(String shopId) {
        return shippingMethods.get(shopId);
    }

    public record BuyNowItem(String productId, String variantId, Quantity quantity) {}

    /** Keeps legacy numeric/string quantity acceptance without carrying an untyped JSON value. */
    public record Quantity(long value, boolean valid) {
        public static Quantity of(long value) {
            return new Quantity(value, value >= 1);
        }
    }

    public record Recipient(
            String recipientName,
            String phone,
            String label,
            String addressLine,
            String provinceCode,
            String districtCode,
            String wardCode,
            String addressVersion,
            String carrierLegacyWardCode,
            String note,
            boolean isDefault,
            boolean isDefaultProvided) {
        public AddressEditCommand addressCommand(boolean makeDefault) {
            return new AddressEditCommand(
                    recipientName,
                    null,
                    phone,
                    label,
                    addressLine,
                    provinceCode,
                    null,
                    districtCode,
                    null,
                    wardCode,
                    null,
                    addressVersion,
                    carrierLegacyWardCode,
                    note,
                    isDefaultProvided ? isDefault : null,
                    makeDefault,
                    null,
                    null,
                    null,
                    null);
        }
    }

    /** Carrier service IDs are provider-owned JSON values; retain their number/string identity. */
    public record ShippingSelection(String provider, Object serviceId, long fee) {}
}
