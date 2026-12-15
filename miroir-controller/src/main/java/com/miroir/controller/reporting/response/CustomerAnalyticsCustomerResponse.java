package com.miroir.controller.reporting.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class CustomerAnalyticsCustomerResponse extends ResponseDto {
    public String id;
    public String name;
    public String email;
    public String status;
    public String createdAt;
    public Boolean profileCompleted;
    public Boolean profileSkipped;
}
