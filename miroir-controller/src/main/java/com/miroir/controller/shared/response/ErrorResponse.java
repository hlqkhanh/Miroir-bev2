package com.miroir.controller.shared.response;

import java.util.List;

/** Optional, typed error details stored in ResultMessage.result. */
public final class ErrorResponse extends ResponseDto {
    public Boolean subscriptionRequired;
    public String planCode;
    public Number retryAfterSeconds;
    public Number cooldownSeconds;
    public String code;
    public String status;
    public String errorMessage;
    public List<String> invalidProductIds;
}
