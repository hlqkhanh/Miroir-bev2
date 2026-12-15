package com.miroir.controller.commerce.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class OrderItemResponse extends ResponseDto {
    public Number lineTotal;
    public String name;
    public String productId;
    public Number quantity;
    public Number unitPrice;
    public String variantId;
    public String color;
    public String imageUrl;
    public String size;
    public String sku;
}
