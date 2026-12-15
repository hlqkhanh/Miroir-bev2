package com.miroir.controller.catalog.response;

import com.miroir.controller.reporting.response.PaginationResponse;
import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class CatalogProductsResponse extends ResponseDto {

    public List<ProductResponse> products;

    public PaginationResponse pagination;
}
