package com.miroir.controller.catalog.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class VariantResponse extends ResponseDto {
    public Boolean active;
    public String color;
    public Number costPrice;
    public String id;
    public String size;
    public String sku;
    public Number stockQuantity;
    public VariantFitMeasurementResponse fitMeasurements;
    public EstimatedFitMeasurementsResponse estimatedFitMeasurements;
}
