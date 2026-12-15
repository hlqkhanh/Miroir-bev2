package com.miroir.application.catalog;

import java.util.Map;

/** Open catalog attributes are compatibility DTOs, not mutable aggregate state. */
public interface ProductDetailsPort {
    void clearImage(String id);

    void clearVariantCost(String id, String variantId);

    void apply(String id, Map<String, Object> attributes);

    void applyChanges(String id, com.miroir.application.catalog.model.ProductChanges changes);

    Map<String, Object> view(String id);
}
