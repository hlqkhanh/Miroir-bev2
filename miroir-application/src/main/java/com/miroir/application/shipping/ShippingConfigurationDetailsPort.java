package com.miroir.application.shipping;

import java.util.Map;

public interface ShippingConfigurationDetailsPort {
    void apply(String shop, String provider, Map<String, Object> metadata);

    void applyMetadata(
            String shop,
            String provider,
            com.miroir.application.shipping.model.ShippingMetadata metadata);
}
