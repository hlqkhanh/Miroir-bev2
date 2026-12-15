package com.miroir.application.catalog;

import java.util.function.Supplier;

/** Optional cache for public read projections; never used for checkout decisions. */
public interface CatalogReadCache {
    <T> T get(String key, Codec<T> codec, Supplier<T> loader);

    default <T> T getHotProduct(String productId, Codec<T> codec, Supplier<T> loader) {
        return loader.get();
    }

    interface Codec<T> {
        String encode(T value);

        T decode(String value);
    }

    static CatalogReadCache disabled() {
        return new CatalogReadCache() {
            @Override
            public <T> T get(String key, Codec<T> codec, Supplier<T> loader) {
                return loader.get();
            }
        };
    }
}
