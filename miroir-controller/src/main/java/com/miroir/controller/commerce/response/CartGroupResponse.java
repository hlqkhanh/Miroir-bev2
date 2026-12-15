package com.miroir.controller.commerce.response;

import com.miroir.controller.identity.response.ShopResponse;
import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class CartGroupResponse extends ResponseDto {
    public Number discountAmount;
    public List<CartGroupItemResponse> items;
    public ShopResponse shop;
    public Number subtotal;
    public Number total;
}
