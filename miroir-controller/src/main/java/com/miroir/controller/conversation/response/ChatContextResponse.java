package com.miroir.controller.conversation.response;

import com.miroir.controller.catalog.response.ProductResponse;
import com.miroir.controller.shared.response.ResponseDto;
import com.miroir.controller.styling.response.OutfitResponse;

public final class ChatContextResponse extends ResponseDto {
    public String type;
    public String productId;
    public String outfitId;
    public String orderId;
    public ProductResponse product;
    public OutfitResponse outfit;
    public String title;
    public String imageUrl;
    public String name;
    public Number price;
    public String shopId;
    public String orderCode;
    public String orderStatus;
    public Number total;
    public Number itemCount;
}
