package com.miroir.application.styling;

public final class TryOnFailure extends RuntimeException {
    private final int status;
    private final String code;

    public TryOnFailure(int s, String c, String m) {
        super(m);
        status = s;
        code = c;
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }
}
