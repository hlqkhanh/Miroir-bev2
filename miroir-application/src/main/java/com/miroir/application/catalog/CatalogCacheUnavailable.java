package com.miroir.application.catalog;

/** No generation-valid catalog value is available within the request's wait budget. */
public final class CatalogCacheUnavailable extends RuntimeException {
    public CatalogCacheUnavailable() {
        super("Catalog is temporarily busy. Please try again shortly.");
    }
}
