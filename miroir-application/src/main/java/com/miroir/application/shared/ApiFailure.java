package com.miroir.application.shared;

public final class ApiFailure extends RuntimeException {
    private final int status;
    private final java.util.Map<String, Object> details;

    public ApiFailure(int status, String message) {
        this(status, message, java.util.Map.of());
    }

    public ApiFailure(int status, String message, java.util.Map<String, Object> details) {
        super(message);
        this.status = status;
        this.details = details;
    }

    public java.util.Map<String, Object> details() {
        return details;
    }

    public int status() {
        return status;
    }

    public static void require(boolean test, int status, String message) {
        if (!test) throw new ApiFailure(status, message);
    }
}
