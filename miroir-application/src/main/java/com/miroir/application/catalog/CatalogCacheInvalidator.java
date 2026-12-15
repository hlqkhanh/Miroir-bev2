package com.miroir.application.catalog;

/** Rotates the shared catalog cache generation in Redis and reports whether the write succeeded. */
@FunctionalInterface
public interface CatalogCacheInvalidator {
    boolean invalidateNow();

    static CatalogCacheInvalidator noop() {
        return () -> true;
    }
}
