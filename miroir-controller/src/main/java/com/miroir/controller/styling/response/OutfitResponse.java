package com.miroir.controller.styling.response;

import com.miroir.controller.shared.response.ResponseDto;
import com.miroir.controller.catalog.response.ProductResponse;

import java.util.List;

public final class OutfitResponse extends ResponseDto {
    public String _id;
    public String id;
    public String name;
    public String title;
    public String description;
    public String gender;
    public String style;
    public String occasion;
    public String imageUrl;
    public List<OutfitItemResponse> items;
    public List<String> productIds;
    public Number totalPrice;
    public Number score;
    public String whyItMatches;
    public List<String> fitWarnings;
    public List<String> fashionTips;
    public String reason;
    public String createdAt;
    public String updatedAt;
    public String shopId;
    public List<String> tags;
    public List<String> styleTags;
    public List<ProductResponse> products;
}
