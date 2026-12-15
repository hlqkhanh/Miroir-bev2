package com.miroir.infrastructure.billing;

import static com.miroir.domain.shared.Values.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.miroir.application.billing.PaymentGateway;
import com.miroir.application.billing.model.*;
import com.miroir.application.shared.ApiFailure;

import vn.payos.PayOS;
import vn.payos.model.v2.paymentRequests.*;

import java.util.*;

public final class PayOsAdapter implements PaymentGateway, AutoCloseable {
    private final String clientId, apiKey, checksum;
    private volatile PayOS client;
    private final ObjectMapper mapper = new ObjectMapper();

    public PayOsAdapter(String clientId, String apiKey, String checksum) {
        this.clientId = clientId;
        this.apiKey = apiKey;
        this.checksum = checksum;
    }

    public void configured() {
        if (clientId == null
                || clientId.isBlank()
                || apiKey == null
                || apiKey.isBlank()
                || checksum == null
                || checksum.isBlank()) throw new ApiFailure(503, "PayOS is not configured.");
    }

    private synchronized PayOS client() {
        configured();
        if (client == null) client = new PayOS(clientId, apiKey, checksum);
        return client;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> map(Object value) {
        return mapper.convertValue(value, Map.class);
    }

    public PaymentLinkResult create(PaymentLinkRequest r) {
        try {
            var builder =
                    CreatePaymentLinkRequest.builder()
                            .orderCode(r.orderCode())
                            .amount(r.amount())
                            .description(str(r.description()))
                            .returnUrl(str(r.returnUrl()))
                            .cancelUrl(str(r.cancelUrl()))
                            .buyerEmail(str(r.buyerEmail()))
                            .buyerName(str(r.buyerName()));
            for (var item : r.items())
                builder.item(
                        PaymentLinkItem.builder()
                                .name(str(item.name()))
                                .quantity(item.quantity())
                                .price(item.price())
                                .build());
            var response = map(client().paymentRequests().create(builder.build()));
            return new PaymentLinkResult(
                    response.get("checkoutUrl") == null ? null : str(response.get("checkoutUrl")),
                    response.get("paymentLinkId") == null
                            ? null
                            : str(response.get("paymentLinkId")),
                    response.containsKey("checkoutUrl"),
                    response.containsKey("paymentLinkId"),
                    response);
        } catch (ApiFailure e) {
            throw e;
        } catch (Exception e) {
            throw new ApiFailure(502, "Could not create PayOS payment link.");
        }
    }

    public PaymentProviderStatus get(long code) {
        try {
            var response = map(client().paymentRequests().get(Long.valueOf(code)));
            return new PaymentProviderStatus(
                    text(response, "status").toUpperCase(Locale.ROOT),
                    number(response.getOrDefault("amountPaid", response.get("amount"))),
                    response);
        } catch (ApiFailure e) {
            throw e;
        } catch (Exception e) {
            throw new ApiFailure(502, "Could not read PayOS payment status.");
        }
    }

    public Map<String, Object> verify(Map<String, Object> b) {
        configured();
        try {
            return map(client().webhooks().verify(b));
        } catch (Exception e) {
            throw new ApiFailure(400, "Invalid PayOS webhook signature.");
        }
    }

    public com.miroir.application.billing.model.VerifiedPayment verify(
            com.miroir.application.billing.command.PaymentWebhookCommand webhook) {
        var payload = new java.util.LinkedHashMap<String, Object>();
        payload.putAll(webhook.extensions());
        payload.put("code", webhook.code());
        payload.put("desc", webhook.desc());
        payload.put("success", webhook.success());
        payload.put("signature", webhook.signature());
        payload.put("data", webhook.data());
        return com.miroir.application.billing.model.VerifiedPayment.fromProvider(verify(payload));
    }

    public void close() {
        if (client != null) client.close();
    }
}
