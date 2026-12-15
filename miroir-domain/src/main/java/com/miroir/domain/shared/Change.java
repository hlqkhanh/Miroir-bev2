package com.miroir.domain.shared;

/** A patch can leave a field unchanged or explicitly assign a value, including null. */
public record Change<T>(boolean specified, T value) {
    public static <T> Change<T> unchanged() {
        return new Change<>(false, null);
    }

    public static <T> Change<T> set(T value) {
        return new Change<>(true, value);
    }
}
