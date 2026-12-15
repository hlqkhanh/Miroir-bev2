package com.miroir.controller.reporting.response;

import com.miroir.controller.billing.response.PlanResponse;
import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class RevenueResponse extends ResponseDto {

    public RevenueSummaryResponse summary;

    public List<PlanResponse> plans;

    public List<RevenueShopResponse> shops;

    public List<RevenueTransactionResponse> transactions;

    public List<RevenueDailyResponse> timeSeries;

    public List<RevenueOutstandingResponse> outstanding;

    public RevenueRangeResponse range;
}
