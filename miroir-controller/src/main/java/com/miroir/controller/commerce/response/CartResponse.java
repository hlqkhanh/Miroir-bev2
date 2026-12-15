package com.miroir.controller.commerce.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class CartResponse extends ResponseDto {
    public String addressId;
    public CartDiscountResponse discount;
    public Number discountAmount;
    public List<CartGroupResponse> groups;
    public String id;
    public Number itemCount;
    public Number subtotal;
    public Number total;
    public String updatedAt;
}
