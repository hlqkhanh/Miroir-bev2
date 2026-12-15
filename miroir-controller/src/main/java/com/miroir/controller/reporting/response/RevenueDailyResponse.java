package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class RevenueDailyResponse extends ResponseDto {
    public String date;
    public Number planRevenue;
    public Number overageRevenue;
    public Number commissionRevenue;
    public Number otherRevenue;
    public Number total;
    public Number transactions;
}
