package com.miroir.application.shared;

import java.util.Map;

public final class ProviderException extends RuntimeException {
    private final int status;
    private final Map<String, Object> data;

    public ProviderException(int s, Map<String, Object> d) {
        super(
                com.miroir.domain.shared.Values.str(
                        d.getOrDefault("message", "External service returned HTTP " + s)));
        status = s;
        data = d;
    }

    public int status() {
        return status;
    }

    public Map<String, Object> data() {
        return data;
    }
}
