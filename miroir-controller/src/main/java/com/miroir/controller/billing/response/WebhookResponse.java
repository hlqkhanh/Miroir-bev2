package com.miroir.controller.billing.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class WebhookResponse extends ResponseDto {

    public Boolean alreadyProcessed;

    public tools.jackson.databind.JsonNode data;
}
