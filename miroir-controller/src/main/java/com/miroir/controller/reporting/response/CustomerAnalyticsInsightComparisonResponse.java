package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class CustomerAnalyticsInsightComparisonResponse extends ResponseDto {
    public String start;
    public String end;
    public CustomerAnalyticsInsightComparisonRegisteredResponse registered;
    public CustomerAnalyticsInsightComparisonMauResponse mau;
    public CustomerAnalyticsInsightComparisonNewUserResponse newUsers;
}
