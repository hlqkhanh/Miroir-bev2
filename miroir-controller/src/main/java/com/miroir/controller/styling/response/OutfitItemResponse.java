package com.miroir.controller.styling.response;

import com.miroir.controller.catalog.response.ProductResponse;
import com.miroir.controller.shared.response.ResponseDto;

public final class OutfitItemResponse extends ResponseDto {
    public String productId;
    public ProductResponse product;
    public String role;
    public String category;
    public Number quantity;
    public String reason;
}
