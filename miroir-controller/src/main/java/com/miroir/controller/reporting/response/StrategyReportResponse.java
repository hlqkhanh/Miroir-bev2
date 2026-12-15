package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class StrategyReportResponse extends ResponseDto {
    public String _id;
    public String cycleId;
    public String ownerId;
    public String createdAt;
    public StrategyReportDataResponse data;
    public String id;
    public String source;
    public StrategyReportStructuredDataResponse structuredData;
    public String text;
}
