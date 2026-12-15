package com.miroir.application.catalog;

import java.util.Map;

/** Persistence boundary for provider-generated search metadata, outside the product aggregate. */
public interface ProductEmbeddingPort {
    void applyEmbedding(String id, Map<String, Object> fields);
}
