package com.miroir.controller.billing.mapper;

import com.miroir.application.billing.command.PaymentWebhookCommand;
import com.miroir.controller.billing.dto.PaymentWebhookRequest;

/** Maps HTTP data to application inputs; contains no business validation. */
public final class PaymentWebhookMapper {
    private PaymentWebhookMapper() {}

    public static PaymentWebhookCommand toCommand(PaymentWebhookRequest request) {
        return new PaymentWebhookCommand(
                request.code,
                request.desc,
                request.success,
                request.signature,
                request.data,
                request.extensions());
    }
}
