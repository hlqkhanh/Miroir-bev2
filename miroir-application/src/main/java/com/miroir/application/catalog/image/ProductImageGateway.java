package com.miroir.application.catalog.image;

import com.miroir.domain.catalog.model.ProductImageSuggestions;

public interface ProductImageGateway {
    record Image(byte[] bytes, String mimeType, String hash) {}

    Image load(String imageUrl);

    ProductImageSuggestions analyze(Image image);

    ProductImageWork.Embedding embed(Image image);
}
