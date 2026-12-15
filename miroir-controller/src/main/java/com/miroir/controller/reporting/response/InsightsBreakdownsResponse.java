package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class InsightsBreakdownsResponse extends ResponseDto {
    public List<LabelCountResponse> gender;
    public List<LabelCountResponse> bodyShape;
    public List<LabelCountResponse> skinTone;
    public List<LabelCountResponse> stylePreferences;
    public List<LabelCountResponse> occasions;
    public List<LabelCountResponse> budgetBuckets;
    public List<LabelCountResponse> styleTags;
    public List<LabelCountResponse> colors;
    public List<LabelCountResponse> ratings;
}
