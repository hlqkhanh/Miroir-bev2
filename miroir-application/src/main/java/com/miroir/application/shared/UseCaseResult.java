package com.miroir.application.shared;

import java.util.Map;

public record UseCaseResult(int status, Map<String, Object> body) {
    public static UseCaseResult ok(Map<String, Object> body) {
        return new UseCaseResult(200, body);
    }

    public static UseCaseResult created(Map<String, Object> body) {
        return new UseCaseResult(201, body);
    }
}
