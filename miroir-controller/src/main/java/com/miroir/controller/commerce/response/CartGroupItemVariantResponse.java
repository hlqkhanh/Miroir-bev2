package com.miroir.controller.commerce.response;

import com.miroir.controller.shared.response.ResponseDto;
import com.miroir.controller.catalog.response.EstimatedFitMeasurementsResponse;

public final class CartGroupItemVariantResponse extends ResponseDto {
    public Boolean active;
    public String color;
    public CartGroupItemVariantFitMeasurementResponse fitMeasurements;
    public EstimatedFitMeasurementsResponse estimatedFitMeasurements;
    public String id;
    public String size;
    public String sku;
    public Number stockQuantity;
}
