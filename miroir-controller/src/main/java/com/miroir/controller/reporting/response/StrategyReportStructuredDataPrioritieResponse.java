package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class StrategyReportStructuredDataPrioritieResponse extends ResponseDto {
    public Number id;
    public String title;
    public List<String> evidences;
    public StrategyReportStructuredDataPrioritieImpactResponse impact;
    public String action;
    public String actionLabel;
}
