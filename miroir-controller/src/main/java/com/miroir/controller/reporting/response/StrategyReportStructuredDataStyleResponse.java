package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class StrategyReportStructuredDataStyleResponse extends ResponseDto {
    public List<StrategyReportStructuredDataStyleTopStyleResponse> topStyles;
    public StrategyReportStructuredDataStyleCustomerProfileResponse customerProfile;
    public List<StrategyReportStructuredDataStyleFavoriteColorResponse> favoriteColors;
    public String advice;
}
