package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class ShopAdviceDataTopProductResponse extends ResponseDto {
    public String productId;
    public String name;
    public Number quantity;
    public Number orderCount;
    public Number collectedRevenue;
}
