package com.miroir.domain.shipping;

public interface ShippingConfigurationRepository {
    ShippingConfiguration find(String shop, String provider);

    void save(ShippingConfiguration configuration);
}
