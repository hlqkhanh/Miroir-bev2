package com.miroir.controller.catalog.response;

import com.miroir.controller.shared.response.ResponseDto;

/** A garment has scalar dimensions; a set has separate top and bottom dimensions. */
public final class EstimatedGarmentMeasurementResponse extends ResponseDto {
    public Number chest;
    public Number hips;
    public Number inseam;
    public Number length;
    public Number shoulder;
    public Number waist;
    public Number sleeveLength;
    public Number outseam;
    public VariantFitMeasurementResponse top;
    public VariantFitMeasurementResponse bottom;
}
