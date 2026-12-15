package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;
import com.miroir.controller.styling.response.FitFeedbackResponse;

import java.util.List;

public final class ShopAdviceDataFitFinderResponse extends ResponseDto {
    public Number opened;
    public Number recommended;
    public Number applied;
    public Number addToCart;
    public Number checkout;
    public List<ShopAdviceDataFitFinderConfidenceDistributionResponse> confidenceDistribution;
    public FitFeedbackResponse feedback;
    public Number sizeReturnCount;
    public Number totalReturns;
    public Number sizeReturnRate;
}
