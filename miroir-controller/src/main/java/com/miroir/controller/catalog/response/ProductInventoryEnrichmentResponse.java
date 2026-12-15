package com.miroir.controller.catalog.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class ProductInventoryEnrichmentResponse extends ResponseDto {
    public String version;
    public String updatedAt;
    public String stockPolicy;
    public String measurementPolicy;
}
