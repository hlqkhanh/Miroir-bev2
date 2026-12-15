package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class CustomerAnalyticsInsightActivityWindowResponse extends ResponseDto {
    public CustomerAnalyticsInsightActivityWindowDauResponse dau;
    public CustomerAnalyticsInsightActivityWindowWauResponse wau;
    public CustomerAnalyticsInsightActivityWindowMauResponse mau;
}
