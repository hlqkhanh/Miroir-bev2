package com.miroir.controller.commerce.response;

import com.miroir.controller.catalog.response.ProductResponse;
import com.miroir.controller.shared.response.ResponseDto;

public final class CartGroupItemResponse extends ResponseDto {
    public Boolean available;
    public String issue;
    public Number lineTotal;
    public ProductResponse product;
    public String productId;
    public Number quantity;
    public String shopId;
    public CartGroupItemVariantResponse variant;
    public String variantId;
}
