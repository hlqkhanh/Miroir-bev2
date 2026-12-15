package com.miroir.application.catalog.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record ProductView(
        String productId,
        String shopId,
        String category,
        List<String> styleTags,
        List<String> colors) {
    public ProductView {
        styleTags = styleTags == null ? null
                : Collections.unmodifiableList(new ArrayList<>(styleTags));
        colors = colors == null ? null
                : Collections.unmodifiableList(new ArrayList<>(colors));
    }
}
