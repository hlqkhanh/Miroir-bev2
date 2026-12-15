package com.miroir.domain.shared;

/** A business rejection, independent of HTTP and persistence. */
public final class DomainViolation extends RuntimeException {
    public enum Kind {
        INVALID_INPUT,
        NOT_FOUND,
        CONFLICT,
        FORBIDDEN
    }

    private final Kind kind;

    public DomainViolation(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }

    public static void require(boolean condition, Kind kind, String message) {
        if (!condition) throw new DomainViolation(kind, message);
    }
}
