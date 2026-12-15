package com.miroir.controller.shipping.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class ShippingRateResponse extends ResponseDto {

    public String provider;

    public String service_id;

    public String service_name;

    public Number fee;

    public String expected_delivery_time;

    public String description;
}
