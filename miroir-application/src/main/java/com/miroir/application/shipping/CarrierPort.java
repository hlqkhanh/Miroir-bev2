package com.miroir.application.shipping;

import com.miroir.application.shipping.model.CarrierRateQuery;
import com.miroir.application.shipping.model.ShippingRate;

import java.util.Map;

public interface CarrierPort {
    ShippingRate fee(CarrierRateQuery query, Map<String, Object> config);

    Map<String, Object> create(Map<String, Object> order, Map<String, Object> config);
}
