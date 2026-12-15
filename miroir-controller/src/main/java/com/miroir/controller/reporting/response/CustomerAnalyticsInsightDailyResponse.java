package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class CustomerAnalyticsInsightDailyResponse extends ResponseDto {
    public String date;
    public Number activeUsers;
    public Number featureEvents;
}
