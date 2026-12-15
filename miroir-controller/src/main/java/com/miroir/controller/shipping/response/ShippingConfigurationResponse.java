package com.miroir.controller.shipping.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class ShippingConfigurationResponse extends ResponseDto {
    public String _id;
    public String createdAt;
    public ShippingCredentialsResponse credentials;
    public String environment;
    public Boolean is_active;
    public String provider;
    public String shopId;
    public String updatedAt;
    public ShippingPickupAddressResponse pickup_address;
    public String shop_code;
    public String shop_name;
    public ShippingPickupAddressResponse legacy_pickup_address;
}
