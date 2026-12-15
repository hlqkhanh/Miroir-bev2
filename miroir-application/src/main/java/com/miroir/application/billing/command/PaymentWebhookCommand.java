package com.miroir.application.billing.command;

import java.util.*;

/** Signed provider data remains an opaque JSON object; protocol fields are explicitly named. */
public record PaymentWebhookCommand(
        String code,
        String desc,
        Boolean success,
        String signature,
        Map<String, Object> data,
        Map<String, Object> extensions) {
    public PaymentWebhookCommand {
        data = data == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(data));
        extensions =
                extensions == null
                        ? Map.of()
                        : Collections.unmodifiableMap(new LinkedHashMap<>(extensions));
    }
}
