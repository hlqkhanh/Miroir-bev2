package com.miroir.infrastructure.billing;

import static com.miroir.domain.shared.Values.*;

import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.shared.ApiFailure;
import com.miroir.infrastructure.json.JacksonJsonAdapter;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

class PayOsInteropTest {
    @Test
    void verifiesExistingNodeSdkSignatureAndRejectsTamperingWithoutNetwork() throws Exception {
        var json = new JacksonJsonAdapter();
        try (var input = getClass().getResourceAsStream("/node-payos-webhook.json")) {
            var fixture = json.decode(new String(input.readAllBytes(), StandardCharsets.UTF_8));
            try (var adapter =
                    new PayOsAdapter("local-client", "local-key", text(fixture, "checksum"))) {
                var webhook = obj(fixture.get("webhook"));
                var data = adapter.verify(webhook);
                assertEquals(12345678, number(data.get("orderCode")));
                assertEquals(200000, number(data.get("amount")));
                var typed =
                        adapter.verify(
                                com.miroir.application.shared.input.SnapshotInputReaders
                                        .readPaymentWebhookCommand(webhook));
                assertEquals(12345678, typed.orderCode());
                assertEquals(200000, typed.amount());
                assertEquals(data, typed.providerData());
                obj(webhook.get("data")).put("amount", 1);
                assertEquals(
                        400,
                        assertThrows(ApiFailure.class, () -> adapter.verify(webhook)).status());
                assertEquals(
                        400,
                        assertThrows(
                                        ApiFailure.class,
                                        () ->
                                                adapter.verify(
                                                        com.miroir.application.shared.input
                                                                .SnapshotInputReaders
                                                                .readPaymentWebhookCommand(
                                                                        webhook)))
                                .status());
            }
        }
    }
}
