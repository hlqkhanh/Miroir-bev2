package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class RevenueSummaryResponse extends ResponseDto {
    public Number grossCollected;
    public Number planRevenue;
    public Number overageRevenue;
    public Number commissionRevenue;
    public Number otherRevenue;
    public Number paidTransactions;
    public Number payingShops;
    public Number averageRevenuePerPayingShop;
    public Number outstandingAmount;
    public Number overdueAmount;
}
