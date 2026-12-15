package com.miroir.controller.styling.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class RecommendationResponse extends ResponseDto {

    public Boolean noMatch;

    public StyleAnalysisResponse analysis;

    public OutfitResponse recommended_outfit;

    public List<OutfitResponse> outfits;

    public List<OutfitResponse> alternatives;

    public List<String> fitWarnings;

    public List<String> fashionTips;

    public RetrievalSummaryResponse retrieval;
}
