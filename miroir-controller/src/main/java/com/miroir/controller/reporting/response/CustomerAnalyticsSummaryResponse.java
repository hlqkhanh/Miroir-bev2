package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class CustomerAnalyticsSummaryResponse extends ResponseDto {
    public Number total;
    public Number today;
    public Number new7d;
    public Number new30d;
    public Number newInRange;
    public Number completedProfiles;
    public Number enabled;
    public Number activeInRange;
    public Number activityRate;
    public Number orders;
    public Number payingCustomers;
}
