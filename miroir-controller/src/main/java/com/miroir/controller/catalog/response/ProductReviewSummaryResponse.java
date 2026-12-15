package com.miroir.controller.catalog.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class ProductReviewSummaryResponse extends ResponseDto {
    public Number averageRating;
    public List<String> commonFeedback;
    public ReviewFitSignalsResponse fitSignals;
    public String productId;
    public Number ratingCount;
    public String summary;
    public String updatedAt;
}
