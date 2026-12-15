package com.miroir.application.shared;

import java.util.Map;

public interface HttpPort {
    Map<String, Object> request(
            String method,
            String url,
            Map<String, String> headers,
            Object body,
            int timeoutSeconds);
}
