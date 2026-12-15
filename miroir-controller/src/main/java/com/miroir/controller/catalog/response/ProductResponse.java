package com.miroir.controller.catalog.response;

import com.miroir.controller.identity.response.ShopResponse;
import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class ProductResponse extends ResponseDto {
    public String availability;
    public String category;
    public List<String> colors;
    public String createdAt;
    public String description;
    public Boolean embeddingStale;
    public String embeddingUpdatedAt;
    public String fitCategory;
    public String fitIntent;
    public String fitType;
    public String gender;
    public String id;
    public String imagePublicId;
    public String imageUrl;
    public String material;
    public String name;
    public List<String> occasionTags;
    public Number price;
    public String shopId;
    public List<String> sizes;
    public Number soldCount;
    public String status;
    public List<String> styleTags;
    public String updatedAt;
    public List<VariantResponse> variants;
    public ShopResponse shop;
    public String _id;
    public String embeddingTextHash;
    public ProductReviewSummaryResponse reviewSummary;
    public ProductReviewSummaryResponse ratingSummary;
    public String deletedAt;
    public String stylingRole;
    public ProductStylistEnrichmentResponse stylistEnrichment;
    public ProductInventoryEnrichmentResponse inventoryEnrichment;
    public ProductDataAdjustmentResponse dataAdjustment;
    public String variantsMigratedAt;
}
