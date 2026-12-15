package com.miroir.controller.catalog.response;

import com.miroir.controller.shared.response.ResponseDto;
import java.util.List;

public final class ProductStylistEnrichmentResponse extends ResponseDto {
    public String version;
    public String enrichedAt;
    public Boolean applicable;
    public Boolean imageReviewed;
    public List<String> needsMerchantConfirmation;
    public List<String> notes;
    public ProductEnrichmentSourcesResponse sources;
    public String visualNotes;
}
