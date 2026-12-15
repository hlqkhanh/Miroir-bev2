package com.miroir.application.catalog.image;

import java.util.List;

public interface ProductImageSearch {
    record Request(
            String text,
            List<String> shopIds,
            double minimumPrice,
            double maximumPrice,
            String gender) {}

    List<String> search(Request request);
}
