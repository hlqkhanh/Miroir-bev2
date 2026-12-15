package com.miroir.application.styling;

public final class AiFailure extends RuntimeException {
    private final int status;
    private final boolean retryable;
    private final String code;

    public AiFailure(int s, String c, String m, boolean r) {
        super(m);
        status = s;
        code = c;
        retryable = r;
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }

    public boolean retryable() {
        return retryable;
    }
}
