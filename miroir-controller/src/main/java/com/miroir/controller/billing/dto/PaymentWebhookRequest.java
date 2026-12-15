package com.miroir.controller.billing.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;

import java.util.*;

/** Provider data stays opaque so signature verification sees every data field unchanged. */
public final class PaymentWebhookRequest {
    public String code;
    public String desc;
    public Boolean success;
    public String signature;
    public Map<String, Object> data;
    private final Map<String, Object> extensions = new LinkedHashMap<>();

    @JsonAnySetter
    public void extension(String name, Object value) {
        extensions.put(name, value);
    }

    public Map<String, Object> extensions() {
        return Collections.unmodifiableMap(extensions);
    }
}
