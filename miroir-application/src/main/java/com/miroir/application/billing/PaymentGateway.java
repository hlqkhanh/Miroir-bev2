package com.miroir.application.billing;

import java.util.Map;

public interface PaymentGateway {
    void configured();

    com.miroir.application.billing.model.PaymentLinkResult create(
            com.miroir.application.billing.model.PaymentLinkRequest request);

    com.miroir.application.billing.model.PaymentProviderStatus get(long orderCode);

    Map<String, Object> verify(Map<String, Object> webhook);

    com.miroir.application.billing.model.VerifiedPayment verify(
            com.miroir.application.billing.command.PaymentWebhookCommand webhook);
}
