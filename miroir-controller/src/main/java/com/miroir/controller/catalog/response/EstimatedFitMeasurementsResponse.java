package com.miroir.controller.catalog.response;

import com.miroir.controller.shared.response.ResponseDto;
import java.util.List;

/** Reference estimates are returned separately from measurements confirmed by the shop. */
public final class EstimatedFitMeasurementsResponse extends ResponseDto {
    public String source;
    public String unit;
    public Boolean verified;
    public String confidence;
    public String declaredSizeLabel;
    public String sizingRole;
    public String convention;
    public String note;
    public String declaredSize;
    public String referenceSize;
    public String basis;
    public EstimatedGarmentMeasurementResponse measurements;
    public List<EstimatedSizeOptionResponse> options;
    public String generatedAt;
    public List<String> existingMeasurementFields;
    public Boolean existingMeasurementsTakePrecedence;
}
