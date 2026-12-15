package com.miroir.application.shipping;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.ApiFailure;
import java.util.*;

public final class CreateShippingOrderSupport {
    private final ShippingConfigSupport configs;
    private final CarrierPort carrier;

    public CreateShippingOrderSupport(ShippingConfigSupport c, CarrierPort p) {
        configs = c;
        carrier = p;
    }

    public Map<String, Object> execute(String shopId, Map<String, Object> order) {
        String provider = text(order, "shippingProvider");
        if ("DEFAULT".equals(provider)) return m("provider", "DEFAULT", "managedByShop", true);
        if (provider.isBlank())
            throw new ApiFailure(500, "Order does not have a selected shipping provider.");
        var config =
                configs.configs(shopId).stream()
                        .filter(c -> provider.equals(c.get("provider")) && yes(c.get("is_active")))
                        .findFirst()
                        .orElseThrow(
                                () ->
                                        new ApiFailure(
                                                500,
                                                "Shipping provider "
                                                        + provider
                                                        + " is not active or configured."));
        var input = copy(order);
        input.put("recipient", configs.carrierAddress(obj(order.get("recipient"))));
        return carrier.create(input, configs.providerConfig(config));
    }
}
