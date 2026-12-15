package com.miroir.controller.catalog.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class EstimatedSizeOptionResponse extends ResponseDto {
    public String declaredSize;
    public String referenceSize;
    public String basis;
    public EstimatedGarmentMeasurementResponse measurements;
}
