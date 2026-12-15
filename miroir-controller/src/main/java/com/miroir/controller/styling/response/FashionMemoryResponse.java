package com.miroir.controller.styling.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;
import java.util.Map;

public final class FashionMemoryResponse extends ResponseDto {
    public String _id;
    public List<String> avoidedColors;
    public List<String> dislikedCategories;
    public List<String> dislikedStyles;
    public List<String> favoriteColors;
    public String fitPreference;
    public String lastUpdatedAt;
    public List<String> likedStyles;
    public List<String> preferredCategories;
    public List<String> preferredOccasions;
    public Map<String, String> sizeHints;
    public String userId;
}
