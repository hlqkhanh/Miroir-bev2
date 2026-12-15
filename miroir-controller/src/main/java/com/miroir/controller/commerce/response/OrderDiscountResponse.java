package com.miroir.controller.commerce.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class OrderDiscountResponse extends ResponseDto {
    public Number amount;
    public Number percent;
    public String productId;
    public String productName;
    public Number quantity;
    public String shopId;
    public String type;
    public Number unitPrice;
    public String variantId;
}
