package com.miroir.controller.styling.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class TryOnResponse extends ResponseDto {

    public String status;

    public String taskId;

    public String productId;

    public String tryOnType;

    public String resultUrl;

    public String errorMessage;

    public tools.jackson.databind.JsonNode providerErrorCode;

    public tools.jackson.databind.JsonNode raw;
}
